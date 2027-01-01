package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyGoal;
import io.github.linusx1402.garrison.ai.DutyZone;
import io.github.linusx1402.garrison.ai.Spread;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.ClaimWalk;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Home guards with an automatic home roam the claimed chunks of their settlement (zone distance, long trips, the way
 * back); a home set by a player keeps the circle. Arenas are not chunk aligned: a claim of {@code r} chunks around the
 * centre chunk reaches at least {@code 16 * r} blocks from the centre in every direction, and its chunks within 4 of
 * the centre chunk are loaded.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ClaimRoamGameTests {
    private ClaimRoamGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "claim_zone_automatic_home", 40, ClaimRoamGameTests::automaticHome);
        GameTestArena.register(event, "claim_zone_player_home", 40, ClaimRoamGameTests::playerHome);
        GameTestArena.register(event, "claim_zone_without_land", 40, ClaimRoamGameTests::withoutLand);
        GameTestArena.register(event, "claim_zone_irregular", 40, ClaimRoamGameTests::irregular);
        GameTestArena.register(event, "claim_zone_never_mixes", 40, ClaimRoamGameTests::neverMixes);
        GameTestArena.register(event, "claim_trip_long", 1500, ClaimRoamGameTests::longTrip);
        GameTestArena.register(event, "claim_trip_stays_inside", 1000, ClaimRoamGameTests::staysInside);
        GameTestArena.register(event, "claim_trip_no_claim", 1000, ClaimRoamGameTests::noClaim);
        GameTestArena.register(event, "claim_trip_return_nearest", 1000, ClaimRoamGameTests::returnsToNearest);
        GameTestArena.register(event, "claim_trip_search_budget", 1000, ClaimRoamGameTests::searchBudget);
        GameTestArena.register(event, "claim_trip_ground_height", 2000, ClaimRoamGameTests::groundHeight);
        GameTestArena.register(event, "claim_trip_never_unloaded", 1500, ClaimRoamGameTests::neverUnloaded);
        GameTestArena.register(event, "claim_guards_spread_out", 3000, ClaimRoamGameTests::spreadOut);
    }

    private static Settlement settlement(GameTestArena a, int chunkRadius) {
        return TestLand.settlement(a.level, SettlementKind.BOARD, a.centre, chunkRadius);
    }

    private static GuardDuty member(Settlement s, BlockPos home) {
        return GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withMembership(Membership.NONE.joined(s.id(), 1L))
                .withHome(Optional.of(GlobalPos.of(s.dimension(), home)));
    }

    private static GuardDuty member(Settlement s) {
        return member(s, s.center());
    }

    private static DutyZone zone(GameTestArena a, Settlement s) {
        return DutyZone.of(member(s), a.data()).orElseThrow();
    }

    private static double flat(Guard guard, BlockPos pos) {
        return Math.hypot(guard.getBlockX() - pos.getX(), guard.getBlockZ() - pos.getZ());
    }

    /** Sets the long trip chance to 1 (every round) and returns what restores it. */
    private static Runnable everyRound() {
        int before = GarrisonConfig.CLAIM_LONG_TRIP_CHANCE.get();
        GarrisonConfig.CLAIM_LONG_TRIP_CHANCE.set(1);
        return () -> GarrisonConfig.CLAIM_LONG_TRIP_CHANCE.set(before);
    }

    /** Gives the settlement exactly these chunks. */
    private static void claim(GameTestArena a, Settlement s, Set<ChunkPos> chunks) {
        GarrisonData d = a.data();
        d.setLand(new SettlementLand(s.id(), d.land(s.id()).map(SettlementLand::level).orElse(SettlementLevel.OUTPOST), chunks, false));
    }

    private static void automaticHome(GameTestArena a) {
        Settlement s = settlement(a, 3);
        GuardDuty duty = member(s);
        a.check(DutyZone.isAutomaticHome(duty, s), "home at the centre is automatic");
        DutyZone zone = DutyZone.of(duty, a.data()).orElseThrow();
        a.check(zone.claim() != null, "zone carries the claim");
        BlockPos far = s.center().offset(45, 0, -45);
        a.check(45 > GarrisonConfig.HOME_RADIUS.get(), "test position is beyond the home radius");
        a.check(zone.distance(far) == 0 && zone.contains(far), "inside the claim beyond homeRadius has distance 0");
        BlockPos out = s.center().offset(200, 0, 0);
        a.check(Math.abs(zone.distance(out) - ClaimWalk.distanceToClaim(out, zone.claim())) < 1e-9, "outside: distance from the claim's edge");
        a.check(zone.distance(out) > 100 && zone.distance(out) < 200, "the edge is nearer than the centre: " + zone.distance(out));
        a.check(zone.returnDistance(out) == zone.distance(out), "return distance counts from the edge");
        RandomSource random = RandomSource.create(1);
        for (int i = 0; i < 200; i++) {
            BlockPos column = zone.randomClaimColumn(random, c -> true).orElseThrow();
            a.check(zone.contains(column), "random column " + column + " lies in the claim");
            a.check(column.getY() == zone.anchor().getY(), "random column keeps the anchor height");
        }
        a.check(zone.randomClaimColumn(random, c -> false).isEmpty(), "no column when nothing is loaded");
        BlockPos nearest = zone.nearestClaimColumn(out).orElseThrow();
        a.check(zone.contains(nearest) && nearest.getX() < out.getX(), "nearest column " + nearest + " is at the claim's east edge");
        a.succeed();
    }

    private static void playerHome(GameTestArena a) {
        Settlement s = settlement(a, 3);
        BlockPos own = s.center().offset(0, 0, 30);
        GuardDuty duty = member(s, own);
        a.check(!DutyZone.isAutomaticHome(duty, s), "a player-set home is not automatic");
        DutyZone zone = DutyZone.of(duty, a.data()).orElseThrow();
        a.check(zone.claim() == null, "no claim for a player-set home");
        BlockPos p = own.offset(40, 0, 0);
        double expected = Math.max(0, 40 - GarrisonConfig.HOME_RADIUS.get());
        a.check(Math.abs(zone.distance(p) - expected) < 1e-6, "distance equals the circle value");
        a.check(zone.randomClaimColumn(RandomSource.create(1), c -> true).isEmpty(), "no claim target");
        a.succeed();
    }

    private static void withoutLand(GameTestArena a) {
        Settlement s = settlement(a, 3);
        a.data().removeLand(s.id());
        DutyZone zone = zone(a, s);
        a.check(zone.claim() == null, "no claim without land");
        BlockPos p = s.center().offset(50, 0, 0);
        a.check(Math.abs(zone.distance(p) - (50 - GarrisonConfig.HOME_RADIUS.get())) < 1e-6, "circle distance as before");
        a.check(Math.abs(zone.returnDistance(p) - 50) < 1e-6, "return distance counts from the centre");
        // Land with no chunks falls back too.
        claim(a, s, Set.of());
        a.check(DutyZone.of(member(s), a.data()).orElseThrow().claim() == null, "empty land means the circle");
        a.succeed();
    }

    private static void irregular(GameTestArena a) {
        Settlement s = settlement(a, 0);
        ChunkPos c = LandGeometry.of(s.center());
        // An L: the centre chunk, two to the east, two to the south.
        Set<ChunkPos> l = new HashSet<>(Set.of(c, new ChunkPos(c.x() + 1, c.z()), new ChunkPos(c.x() + 2, c.z()),
                new ChunkPos(c.x(), c.z() + 1), new ChunkPos(c.x(), c.z() + 2)));
        claim(a, s, l);
        DutyZone zone = zone(a, s);
        BlockPos hole = new BlockPos(c.getMinBlockX() + 24, s.center().getY(), c.getMinBlockZ() + 24);
        a.check(!l.contains(LandGeometry.of(hole)) && zone.distance(hole) > 0, "the hollow of the L is outside, no bounding box");
        BlockPos arm = new BlockPos(c.getMinBlockX() + 40, s.center().getY(), c.getMinBlockZ() + 3);
        a.check(zone.distance(arm) == 0, "the arm is inside");
        RandomSource random = RandomSource.create(3);
        for (int i = 0; i < 200; i++) {
            a.check(zone.contains(zone.randomClaimColumn(random, x -> true).orElseThrow()), "random column in the L");
        }
        a.succeed();
    }

    private static void neverMixes(GameTestArena a) {
        Settlement s = settlement(a, 0);
        Settlement other = TestLand.settlement(a.level, SettlementKind.BOARD, a.at(160, 0), 0);
        DutyZone zone = zone(a, s);
        a.check(zone.distance(other.center()) > 100, "the other settlement's land is not this guard's: " + zone.distance(other.center()));
        a.succeed();
    }

    private static void longTrip(GameTestArena a) {
        Runnable restore = everyRound();
        Settlement s = settlement(a, 3);
        BlockPos start = a.centre;
        Guard guard = a.guard(start, member(s));
        double[] farthest = {0};
        a.helper.onEachTick(() -> farthest[0] = Math.max(farthest[0], flat(guard, start)));
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(farthest[0] > 40, "guard reached " + farthest[0] + " blocks from its start"))
                .thenExecute(() -> {
                    restore.run();
                    a.succeed();
                });
    }

    /** Six guards placed together spread over the claim: far from their nearest neighbour after a while, all on the land. */
    private static void spreadOut(GameTestArena a) {
        Settlement s = settlement(a, 3);
        DutyZone zone = zone(a, s);
        List<Guard> guards = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            guards.add(a.guard(a.centre.offset(i % 3, 0, i / 3), member(s)));
        }
        double[] worst = {0};
        a.helper.startSequence().thenExecuteFor(2800, () -> {
            for (Guard g : guards) worst[0] = Math.max(worst[0], zone.distance(g.blockPosition()));
        }).thenExecute(() -> {
            double sum = 0;
            for (Guard g : guards) {
                List<BlockPos> others = new ArrayList<>();
                for (Guard o : guards) if (o != g) others.add(o.blockPosition());
                sum += Spread.nearest(g.blockPosition(), others);
            }
            double mean = sum / guards.size();
            a.check(mean >= 28, "mean distance to the nearest other guard is " + mean);
            a.check(worst[0] <= 3, "a guard left the land by " + worst[0]);
            a.succeed();
        });
    }


    private static void staysInside(GameTestArena a) {
        Runnable restore = everyRound();
        Settlement s = settlement(a, 3);
        DutyZone zone = zone(a, s);
        Guard guard = a.guard(a.centre, member(s));
        double[] worst = {0};
        a.helper.startSequence().thenExecuteFor(900, () -> worst[0] = Math.max(worst[0], zone.distance(guard.blockPosition())))
                .thenExecute(() -> {
                    restore.run();
                    a.check(worst[0] <= GarrisonConfig.CHASE_HOME.get(), "guard strayed " + worst[0] + " blocks from the claim");
                    a.succeed();
                });
    }

    private static void noClaim(GameTestArena a) {
        Runnable restore = everyRound();
        Settlement s = settlement(a, 3);
        // A home of its own: the circle, no long trips.
        Guard guard = a.guard(a.at(10, 0), member(s, a.centre.offset(5, 0, 0)));
        a.helper.startSequence().thenExecuteFor(900, () -> {
            a.check(flat(guard, a.centre) <= GarrisonConfig.HOME_RADIUS.get() + 6, "guard left its home radius: " + flat(guard, a.centre));
            a.check(DutyGoal.claimTarget(guard) == null, "no claim trip for a home of its own");
        }).thenExecute(() -> {
            restore.run();
            a.succeed();
        });
    }

    private static void returnsToNearest(GameTestArena a) {
        // The claim lies east of the centre (a strip of 3 loaded chunks); the guard stands well south of it.
        Settlement s = settlement(a, 0);
        ChunkPos from = LandGeometry.of(a.at(16, 0));
        Set<ChunkPos> strip = new HashSet<>();
        for (int x = 0; x < 3; x++) strip.add(new ChunkPos(from.x() + x, from.z()));
        claim(a, s, strip);
        DutyZone zone = zone(a, s);
        BlockPos start = a.at(40, 56);
        Guard guard = a.guard(start, member(s));
        a.check(zone.distance(guard.blockPosition()) > 20, "guard starts outside the claim");
        BlockPos nearest = zone.nearestClaimColumn(start).orElseThrow();
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(zone.contains(guard.blockPosition()), "guard is back in the claim: at " + guard.blockPosition() + " start " + start + " claim " + strip + " nearest " + nearest + " dist " + zone.distance(guard.blockPosition())))
                .thenExecute(() -> {
                    a.check(flat(guard, nearest) <= 40, "guard returned near " + nearest + ", stands at " + guard.blockPosition());
                    a.check(flat(guard, a.centre) > 30, "guard did not go to the centre");
                    a.succeed();
                });
    }

    private static void searchBudget(GameTestArena a) {
        Runnable restore = everyRound();
        Settlement s = settlement(a, 3);
        Guard guard = a.guard(a.centre, member(s));
        int window = 600;
        int[] before = {0};
        a.helper.startSequence()
                .thenExecute(() -> before[0] = DutyGoal.searches(guard))
                .thenIdle(window)
                .thenExecute(() -> {
                    restore.run();
                    int searches = DutyGoal.searches(guard) - before[0];
                    // One search per leg of about 16 blocks and per round; a free-running goal would search every tick.
                    a.check(searches <= window / 10, "searches in " + window + " ticks: " + searches);
                    a.succeed();
                });
    }

    private static void groundHeight(GameTestArena a) {
        Runnable restore = everyRound();
        // A one block high plateau under the whole eastern part of the loaded land (the claim reaches at most 79 east).
        int plateauFrom = 24;
        for (int x = plateauFrom; x <= 80; x++) {
            for (int z = -80; z <= 80; z++) a.level.setBlockAndUpdate(a.at(x, z), Blocks.STONE.defaultBlockState());
        }
        Settlement s = settlement(a, 4);
        Guard guard = a.guard(a.centre, member(s));
        int base = a.centre.getY();
        int[] seen = {0, 0};
        a.helper.onEachTick(() -> {
            BlockPos target = DutyGoal.claimTarget(guard);
            if (target == null) return;
            boolean high = target.getX() - a.centre.getX() >= plateauFrom;
            a.check(target.getY() == base + (high ? 1 : 0), "target " + target + " is not at the ground height " + (base + (high ? 1 : 0)));
            seen[high ? 1 : 0]++;
        });
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(seen[0] > 0 && seen[1] > 0, "targets seen on the flat part " + seen[0] + " and on the plateau " + seen[1]))
                .thenExecute(() -> {
                    restore.run();
                    a.succeed();
                });
    }

    /** The claim reaches far past the loaded ground: no trip target lies in a chunk that is not loaded. */
    private static void neverUnloaded(GameTestArena a) {
        Runnable restore = everyRound();
        Settlement s = settlement(a, 8);
        Guard guard = a.guard(a.centre, member(s));
        int[] seen = {0};
        a.helper.onEachTick(() -> {
            BlockPos target = DutyGoal.claimTarget(guard);
            if (target == null) return;
            seen[0]++;
            ChunkPos c = LandGeometry.of(target);
            a.check(a.level.hasChunk(c.x(), c.z()), "target " + target + " lies in an unloaded chunk");
        });
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(seen[0] > 20, "claim trips seen: " + seen[0]))
                .thenIdle(300)
                .thenExecute(() -> {
                    restore.run();
                    a.succeed();
                });
    }
}
