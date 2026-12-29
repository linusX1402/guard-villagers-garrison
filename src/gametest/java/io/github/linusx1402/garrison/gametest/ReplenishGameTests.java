package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.data.Replenishing;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.naming.GuardNaming;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.ReplenishRules;
import io.github.linusx1402.garrison.support.Replenisher;
import io.github.linusx1402.garrison.worldgen.BuildingSpots;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Guards of barracks, guard towers and armouries come back (feature/guard-replenish). */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ReplenishGameTests {
    private static final int Z = -700_000;
    private static final long DAY = ReplenishRules.DAY_TICKS;
    private static final String BARRACKS = "guardvillagersgarrison:village/plains/barracks";

    private ReplenishGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        reg(event, "replenish_spots_match_worldgen_markers", 60, ReplenishGameTests::spotsMatch);
        reg(event, "replenish_dead_guard_comes_back_once", 80, ReplenishGameTests::deadComesBack);
        reg(event, "replenish_recruited_guard_is_replaced", 80, ReplenishGameTests::recruitedReplaced);
        reg(event, "replenish_unloaded_guard_is_not_replaced", 80, ReplenishGameTests::unloadedKept);
        reg(event, "replenish_one_at_a_time", 80, ReplenishGameTests::oneAtATime);
        reg(event, "replenish_waits_for_player_near", 80, ReplenishGameTests::waitsForPlayer);
        reg(event, "replenish_waits_without_villager", 80, ReplenishGameTests::waitsWithoutVillager);
        reg(event, "replenish_waits_during_raid", 80, ReplenishGameTests::waitsDuringRaid);
        reg(event, "replenish_waits_at_cap", 80, ReplenishGameTests::waitsAtCap);
        reg(event, "replenish_blocked_spot_waits", 80, ReplenishGameTests::blockedSpot);
        reg(event, "replenish_armoury_and_name_and_membership", 120, ReplenishGameTests::gearNameMembership);
        reg(event, "replenish_lost_before_first_scan_comes_back", 80, ReplenishGameTests::lostBeforeFirstScan);
        reg(event, "replenish_town_guard_does_not_stand_in", 80, ReplenishGameTests::townGuardStaysTownGuard);
        reg(event, "replenish_server_tick_runs_the_scan", 260, ReplenishGameTests::serverTick);
        reg(event, "replenish_off_in_config", 80, ReplenishGameTests::offInConfig);
        reg(event, "replenish_no_chunk_is_loaded_by_a_scan", 80, ReplenishGameTests::noChunkLoaded);
    }

    private static int slot;

    private static void reg(RegisterGameTestsEvent event, String name, int ticks, Consumer<M3aArena> body) {
        M3aArena.register(event, name, ticks, -2_000 * slot++, Z, body);
    }

    // ------------------------------------------------------------------ fixture

    /** A village with garrison building pieces in a structure start in the loaded chunk, and its settlement. */
    private static final class Village {
        final M3aArena a;
        final BlockPos origin;
        final Settlement settlement;
        final List<Guard> guards = new ArrayList<>();

        Village(M3aArena a) {
            this.a = a;
            this.origin = a.ground(0, 0);
            this.settlement = settlementScannedLate(a, origin);
            a.onRelease(() -> {
                chunk().setAllStarts(new HashMap<>());
                a.data().removeSettlement(settlement.id());
                // only this one: other tests of this class may be running
                Set<UUID> others = new HashSet<>();
                a.data().settlements().forEach(s -> others.add(s.id()));
                Replenishing.get(a.level.getServer()).retainOnly(others);
            });
        }

        /**
         * A settlement whose next scan by the real server tick is over 140 ticks away. The tests pass their own times to the scan,
         * so a real one in between would see a timer that is long over and spawn a guard. The id decides the tick.
         */
        private static Settlement settlementScannedLate(M3aArena a, BlockPos origin) {
            while (true) {
                Settlement s = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), origin);
                int sinceScan = Math.floorMod(Rosters.now(a.level.getServer()) + s.id().hashCode(), Replenisher.SCAN_TICKS);
                if (sinceScan >= 1 && sinceScan < 60) return s;
                a.data().removeSettlement(s.id());
            }
        }

        ChunkAccess chunk() {
            return a.level.getChunkAt(origin);
        }

        /** Replaces the start with pieces of the given templates, all at the origin with the rotation. */
        Village pieces(Rotation rotation, String... templates) {
            var manager = a.level.getStructureTemplateManager();
            List<StructurePiece> list = new ArrayList<>();
            for (String id : templates) {
                SinglePoolElement element = StructurePoolElement.single(id).apply(StructureTemplatePool.Projection.RIGID);
                list.add(new PoolElementStructurePiece(manager, element, origin, 0, rotation,
                        element.getBoundingBox(manager, origin, rotation), LiquidSettings.APPLY_WATERLOGGING));
            }
            Structure structure = a.level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(Identifier.withDefaultNamespace("village_plains"));
            chunk().setAllStarts(new HashMap<>(java.util.Map.of(structure,
                    new StructureStart(structure, ChunkPos.containing(origin), 0, new PiecesContainer(list)))));
            return this;
        }

        List<BuildingSpots.Spot> spots() {
            return BuildingSpots.of(a.level, a.data(), settlement).orElseThrow(() -> new AssertionError("no spots found"));
        }

        /** Solid floor under every spot and free air in it. */
        Village floors() {
            for (BuildingSpots.Spot s : spots()) {
                BlockPos below = s.pos().below();
                a.level.setBlock(below, Blocks.STONE.defaultBlockState(), 3);
                a.level.setBlock(s.pos(), Blocks.AIR.defaultBlockState(), 3);
                a.level.setBlock(s.pos().above(), Blocks.AIR.defaultBlockState(), 3);
                a.onRelease(() -> a.level.setBlock(below, Blocks.AIR.defaultBlockState(), 3));
            }
            return this;
        }

        Guard guardAt(BuildingSpots.Spot spot, boolean noAi) {
            Guard g = GuardSpawns.replacement(a.level, spot.pos(), a.level.getRandom(), spot.armoury(), settlement);
            a.check(g != null, "guard created");
            g.setNoAi(noAi);
            g.setPersistenceRequired();
            a.track(g);
            Rosters.update(g);
            return g;
        }

        /** A guard at every spot except the first {@code skip}, then the first two scans so the village counts as seen. */
        void fill(int skip) {
            List<BuildingSpots.Spot> all = spots();
            for (int i = skip; i < all.size(); i++) guards.add(guardAt(all.get(i), true));
        }

        void seen() {
            scan(0);
            scan(3 * DAY);
        }

        Optional<Guard> scan(long now) {
            Optional<Guard> g = Replenisher.scan(a.level.getServer(), settlement, now);
            g.ifPresent(x -> {
                x.setNoAi(true);
                x.setPersistenceRequired();
                a.track(x);
                guards.add(x);
            });
            return g;
        }

        Replenishing.Entry state() {
            return Replenishing.get(a.level.getServer()).entry(settlement.id());
        }

        int members() {
            return a.data().members(settlement.id()).size();
        }

        boolean onRoster(Guard g) {
            return a.data().members(settlement.id()).stream().anyMatch(e -> e.guard().equals(g.getUUID()));
        }
    }

    private static Villager villager(M3aArena a, Village v) {
        Villager villager = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(2, 2);
        villager.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        villager.setNoAi(true);
        villager.setPersistenceRequired();
        a.level.addFreshEntity(villager);
        a.track(villager);
        return villager;
    }

    private static Village barracks(M3aArena a) {
        Village v = new Village(a).pieces(Rotation.NONE, BARRACKS);
        v.floors();
        a.check(v.spots().size() >= 2, "the barracks has at least two guard markers, has " + v.spots().size());
        return v;
    }

    // ------------------------------------------------------------------ tests

    private static void spotsMatch(M3aArena a) {
        Village v = new Village(a);
        String[] types = {"barracks", "guard_tower_1", "guard_tower_2", "armoury"}; // plains
        for (Rotation rotation : Rotation.values()) {
            for (String type : types) {
                String id = "guardvillagersgarrison:village/plains/" + type;
                v.pieces(rotation, id, "guardvillagersgarrison:village/plains/stable");
                StructureTemplate template = a.level.getStructureTemplateManager().getOrEmpty(Identifier.parse(id));
                Set<BlockPos> expected = new HashSet<>();
                template.filterBlocks(v.origin, new StructurePlaceSettings().setRotation(rotation), Blocks.STRUCTURE_BLOCK).stream()
                        .filter(b -> b.nbt() != null && GuardSpawns.MARKER.equals(b.nbt().getStringOr("metadata", "")))
                        .forEach(b -> expected.add(b.pos()));
                a.check(!expected.isEmpty(), type + " has markers");
                List<BuildingSpots.Spot> spots = v.spots();
                Set<BlockPos> got = new HashSet<>();
                spots.forEach(s -> got.add(s.pos()));
                a.check(got.equals(expected), type + " " + rotation + ": spots " + got + " expected " + expected);
                a.check(spots.stream().allMatch(s -> s.armoury() == type.equals("armoury")), type + " armoury flag");
            }
        }
        a.finish();
    }

    private static void deadComesBack(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        v.fill(0);
        v.seen();
        int target = v.guards.size();
        Guard victim = v.guards.get(0);
        BlockPos spot = victim.blockPosition();
        victim.kill(a.level);
        a.later(3, () -> {
            a.check(!v.onRoster(victim), "a dead guard is off the roster");
            a.check(v.scan(3 * DAY + 1).isEmpty(), "the timer starts, nothing spawns yet");
            long due = v.state().nextDue();
            a.check(due >= 3 * DAY + 1 + DAY && due <= 3 * DAY + 1 + 2 * DAY, "due in 1 to 2 days, is " + (due - 3 * DAY - 1));
            a.check(v.scan(due - 1).isEmpty(), "not before it is due");
            Optional<Guard> back = v.scan(due);
            a.check(back.isPresent(), "the guard comes back when due");
            a.check(back.get().blockPosition().equals(spot), "at the free spot, " + back.get().blockPosition() + " vs " + spot);
            a.check(v.state().tracked().contains(back.get().getUUID()) && !v.state().tracked().contains(victim.getUUID()), "tracked");
            a.check(v.scan(due + 5 * DAY).isEmpty() && v.scan(due + 10 * DAY).isEmpty(), "only once");
            a.check(v.members() == target, "back to the target, " + v.members() + " of " + target);
            a.check(v.state().nextDue() == ReplenishRules.NONE, "no timer when full");
            a.finish();
        });
    }

    private static void recruitedReplaced(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        v.fill(0);
        v.seen();
        int target = v.guards.size();
        Guard recruited = v.guards.get(0);
        UUID player = UUID.randomUUID();
        GuardDuty duty = recruited.getData(ModAttachments.GUARD_DUTY);
        recruited.setData(ModAttachments.GUARD_DUTY, duty.withCommander(Optional.of(player)));
        Rosters.update(recruited);
        a.check(recruited.isAlive() && !v.onRoster(recruited) || a.data().members(v.settlement.id()).stream()
                .noneMatch(e -> e.guard().equals(recruited.getUUID()) && e.owner().isEmpty()), "an owned guard is not counted");
        a.check(v.scan(3 * DAY + 1).isEmpty(), "the timer starts");
        long due = v.state().nextDue();
        a.check(due != ReplenishRules.NONE, "a timer runs");
        // the recruited guard still stands where it was: its spot is taken, so move it away
        recruited.setPos(recruited.getX() + 30, recruited.getY(), recruited.getZ());
        Optional<Guard> back = v.scan(due);
        a.check(back.isPresent(), "a replacement comes for the recruited guard");
        a.check(recruited.isAlive(), "the recruited guard is kept");
        a.check(v.state().tracked().contains(back.get().getUUID()) && !v.state().tracked().contains(recruited.getUUID()), "the recruit is no longer tracked");
        a.check(v.scan(due + 5 * DAY).isEmpty(), "only one");
        a.check(v.state().tracked().size() == target, "target reached again");
        a.finish();
    }

    private static void unloadedKept(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        v.fill(1);
        UUID unloaded = UUID.randomUUID();
        a.data().putRoster(new RosterEntry(unloaded, "", Optional.empty(), Optional.of(v.settlement.id()), GuardRole.HOME,
                Optional.empty(), GlobalPos.of(a.level.dimension(), v.origin), 0L, 0L, false, false, Optional.empty()));
        a.onRelease(() -> a.data().removeRoster(unloaded));
        Replenishing.get(a.level.getServer()).put(new Replenishing.Entry(v.settlement.id(), ReplenishRules.NONE, true, Set.of(unloaded)));
        a.check(a.data().members(v.settlement.id()).stream().anyMatch(e -> e.guard().equals(unloaded)), "roster entry is there");
        a.check(v.scan(DAY).isEmpty() && v.scan(5 * DAY).isEmpty() && v.scan(20 * DAY).isEmpty(), "nothing replaces a guard that is only unloaded");
        a.check(v.state().nextDue() == ReplenishRules.NONE && v.state().tracked().contains(unloaded), "no timer, still tracked");
        // control: once it is gone from the roster the village does get one back
        a.data().removeRoster(unloaded);
        a.check(v.scan(30 * DAY).isEmpty(), "timer starts");
        a.check(v.scan(30 * DAY + 3 * DAY).isPresent(), "a guard that is really gone is replaced");
        a.finish();
    }

    private static void oneAtATime(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        int target = v.spots().size();
        a.check(v.scan(0).isEmpty() && v.state().nextDue() >= DAY && !v.state().seen(), "first sight waits a full interval");
        a.check(v.scan(DAY - 1).isEmpty() && v.members() == 0, "nothing before the first interval is over");
        Optional<Guard> first = v.scan(3 * DAY);
        a.check(first.isPresent() && v.members() == 1, "one guard after the first interval");
        a.check(v.state().seen() && v.state().nextDue() >= 4 * DAY, "the next one is a full interval away");
        a.check(v.scan(3 * DAY + 100).isEmpty() && v.members() == 1, "not two at once");
        long due = v.state().nextDue();
        a.check(v.scan(due).isPresent() && v.members() == 2, "the second when due");
        a.check(target < 3 || v.state().nextDue() > due, "and the next timer runs");
        a.finish();
    }

    /** Dead guard, timer started, and {@code due} returned; the village has the one missing spot. */
    private static long oneMissing(Village v) {
        v.fill(0);
        v.seen();
        Guard victim = v.guards.get(0);
        victim.kill(v.a.level);
        Rosters.update(victim);
        v.a.check(v.scan(3 * DAY + 1).isEmpty(), "timer starts");
        return v.state().nextDue();
    }

    private static void waitsForPlayer(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        long due = oneMissing(v);
        BlockPos missing = v.spots().stream().map(BuildingSpots.Spot::pos)
                .filter(p -> v.guards.stream().noneMatch(g -> g.isAlive() && g.blockPosition().equals(p))).findFirst().orElseThrow();
        ServerPlayer player = a.player(missing, false);
        a.check(v.scan(due).isEmpty() && v.scan(due + 1000).isEmpty(), "waits while a player is near");
        a.check(v.state().nextDue() == due, "stays due");
        player.setPos(player.getX() + 100, player.getY(), player.getZ());
        a.check(v.scan(due + 2000).isPresent(), "comes once the player is away");
        a.finish();
    }

    private static void waitsWithoutVillager(M3aArena a) {
        Village v = barracks(a);
        long due = oneMissing(v);
        a.check(v.scan(due).isEmpty(), "no villager, no guard");
        a.check(v.state().nextDue() == due, "still due");
        villager(a, v);
        a.check(v.scan(due + 200).isPresent(), "with a villager it comes");
        a.finish();
    }

    private static void waitsDuringRaid(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        long due = oneMissing(v);
        ClericRaidGameTests.putRaid(a, v.origin);
        a.onRelease(() -> ClericRaidGameTests.removeRaid(a));
        a.check(v.scan(due).isEmpty() && v.scan(due + 500).isEmpty(), "waits during a raid");
        ClericRaidGameTests.removeRaid(a);
        a.check(v.scan(due + 1000).isPresent(), "comes after the raid");
        a.finish();
    }

    private static void waitsAtCap(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        long due = oneMissing(v);
        GarrisonConfig.SETTLEMENT_GUARD_CAP.set(v.members());
        a.onRelease(() -> GarrisonConfig.SETTLEMENT_GUARD_CAP.set(GarrisonConfig.SETTLEMENT_GUARD_CAP.getDefault()));
        a.check(v.scan(due).isEmpty() && v.scan(due + 500).isEmpty(), "waits at the cap");
        a.check(v.state().nextDue() == due, "still due");
        GarrisonConfig.SETTLEMENT_GUARD_CAP.set(GarrisonConfig.SETTLEMENT_GUARD_CAP.getDefault());
        a.check(v.scan(due + 1000).isPresent(), "comes once there is room");
        a.finish();
    }

    private static void blockedSpot(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        BlockPos spot = v.spots().get(0).pos();
        long due = oneMissing(v);
        a.level.setBlock(spot, Blocks.STONE.defaultBlockState(), 3);
        a.onRelease(() -> a.level.setBlock(spot, Blocks.AIR.defaultBlockState(), 3));
        a.check(v.scan(due).isEmpty() && v.scan(due + 500).isEmpty(), "a blocked spot is not used");
        a.check(v.state().nextDue() == due, "still due");
        a.level.setBlock(spot, Blocks.AIR.defaultBlockState(), 3);
        Optional<Guard> back = v.scan(due + 1000);
        a.check(back.isPresent() && back.get().blockPosition().equals(spot), "comes to the freed spot");
        a.finish();
    }

    private static void gearNameMembership(M3aArena a) {
        Village v = new Village(a).pieces(Rotation.NONE, "guardvillagersgarrison:village/plains/armoury");
        v.floors();
        villager(a, v);
        BuildingSpots.Spot spot = v.spots().get(0);
        a.check(spot.armoury(), "armoury spot");
        Guard fresh = GuardSpawns.replacement(a.level, spot.pos(), a.level.getRandom(), spot.armoury(), v.settlement);
        a.track(fresh);
        // a worldgen guard as the control: pending village, tagged like a building guard
        Guard worldgen = a.guard(a.ground(6, 6), GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE), false);
        GuardSpawns.applyBuildingGear(worldgen, a.level, 7L, true);
        a.check(fresh.entityTags().contains(GuardNaming.BUILDING_TAG), "tagged as a building guard");
        a.check(fresh.hasCustomName(), "named at once");
        a.check(fresh.getData(ModAttachments.GUARD_DUTY).membership().settlement().equals(Optional.of(v.settlement.id())), "member of this village");
        a.later(60, () -> {
            GuardDuty r = fresh.getData(ModAttachments.GUARD_DUTY), w = worldgen.getData(ModAttachments.GUARD_DUTY);
            a.check(r.membership().settlement().equals(Optional.of(v.settlement.id())), "still a member");
            a.check(r.role() == w.role(), "same role as a worldgen guard: " + r.role() + " vs " + w.role());
            a.check(r.role() != GuardRole.UNASSIGNED, "got a role");
            a.check(r.home().isPresent() == w.home().isPresent(), "same home state");
            a.check(r.owner().isEmpty(), "no owner");
            a.check(v.onRoster(fresh), "on the roster of this village");
            a.finish();
        });
    }

    /** An old world: the building guards were gone before the mod knew of this feature, only town guards are left. */
    private static void lostBeforeFirstScan(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        Set<UUID> town = new HashSet<>();
        for (int i = 0; i < 4; i++) {
            Guard g = a.guard(v.origin.offset(20 + i, 0, 0), GuardDuty.UNASSIGNED.withMembership(
                    io.github.linusx1402.garrison.settlement.Memberships.joined(GuardDuty.UNASSIGNED, v.settlement.id(), 0L).membership()), true);
            Rosters.update(g);
            town.add(g.getUUID());
        }
        a.check(v.scan(0).isEmpty() && !v.state().seen(), "first sight waits a full interval");
        Optional<Guard> back = v.scan(3 * DAY);
        a.check(back.isPresent(), "then a guard comes back, although town guards are there");
        a.check(v.state().tracked().equals(Set.of(back.get().getUUID())), "no town guard counts as a building guard");
        a.finish();
    }

    /** Nothing here calls the scan: the server tick has to. */
    private static void serverTick(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        v.fill(1);
        int before = v.members();
        Replenishing.get(a.level.getServer()).put(new Replenishing.Entry(v.settlement.id(), Rosters.now(a.level.getServer()) - 1, true, Set.of()));
        a.later(Replenisher.SCAN_TICKS + 10, () -> {
            a.level.getEntitiesOfClass(Guard.class, new net.minecraft.world.phys.AABB(v.origin).inflate(60)).forEach(a::track);
            a.check(v.members() == before + 1, "the due guard came by itself, members " + before + " -> " + v.members());
            a.finish();
        });
    }

    /** All building guards of a new village die during its first interval: the town guard there must not count for them. */
    private static void townGuardStaysTownGuard(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        v.fill(0);
        Guard town = a.guard(v.origin.offset(20, 0, 0), GuardDuty.UNASSIGNED.withMembership(
                io.github.linusx1402.garrison.settlement.Memberships.joined(GuardDuty.UNASSIGNED, v.settlement.id(), 0L).membership()), true);
        Rosters.update(town);
        a.check(v.scan(0).isEmpty(), "first sight waits");
        for (Guard g : v.guards) g.kill(a.level);
        a.later(30, () -> {
            a.check(v.scan(DAY / 2).isEmpty() && v.state().tracked().isEmpty(), "all building guards are gone");
            Optional<Guard> back = v.scan(3 * DAY);
            a.check(back.isPresent(), "one comes back after the first interval");
            a.check(!v.state().tracked().contains(town.getUUID()), "the town guard is not taken for a building guard");
            a.finish();
        });
    }

    private static void offInConfig(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        GarrisonConfig.REPLENISH_MIN_DAYS.set(0);
        a.onRelease(() -> GarrisonConfig.REPLENISH_MIN_DAYS.set(GarrisonConfig.REPLENISH_MIN_DAYS.getDefault()));
        a.check(v.scan(0).isEmpty() && v.scan(10 * DAY).isEmpty() && v.scan(20 * DAY).isEmpty(), "off: nothing spawns");
        a.check(v.members() == 0, "no guards");
        a.check(v.state().equals(Replenishing.Entry.fresh(v.settlement.id())), "off: no state is written");
        GarrisonConfig.REPLENISH_MIN_DAYS.set(GarrisonConfig.REPLENISH_MIN_DAYS.getDefault());
        GarrisonConfig.REPLENISH_MAX_DAYS.set(0);
        a.onRelease(() -> GarrisonConfig.REPLENISH_MAX_DAYS.set(GarrisonConfig.REPLENISH_MAX_DAYS.getDefault()));
        a.check(v.scan(30 * DAY).isEmpty() && v.members() == 0, "0 in max is off too");
        a.finish();
    }

    private static void noChunkLoaded(M3aArena a) {
        Village v = barracks(a);
        villager(a, v);
        // a village whose centre chunk is not loaded
        BlockPos farAway = v.origin.offset(20_000, 0, 20_000);
        Settlement far = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), farAway);
        a.onRelease(() -> a.data().removeSettlement(far.id()));
        int before = a.level.getChunkSource().getLoadedChunksCount();
        a.check(Replenisher.scan(a.level.getServer(), far, 3 * DAY).isEmpty(), "unloaded village: nothing");
        a.check(Replenishing.get(a.level.getServer()).entry(far.id()).equals(Replenishing.Entry.fresh(far.id())), "its state is not touched");
        // the loaded one, with unloaded chunks inside its radius
        v.scan(0);
        v.scan(3 * DAY);
        a.check(a.level.getChunkSource().getLoadedChunksCount() == before, "no chunk was loaded by the scans: " + before + " -> "
                + a.level.getChunkSource().getLoadedChunksCount());
        a.finish();
    }
}
