package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.StrayDriftGoal;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Caps;
import io.github.linusx1402.garrison.settlement.Zone;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Phase 3 "Personal guards and strays" (M3c-S2): strays drift to the nearest village settlement with room within
 * {@code strayVillageRange} and join it on arrival. Each test runs in its own environment (its own batch), so the
 * config values it lowers do not reach other tests; they are restored in every exit path.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StrayDriftGameTests {
    private static final int Z = -136_000;
    /** Start distance base: the land is 3x3 chunks, so a stray at this distance plus 40 is well outside it. */
    private static final int RADIUS = 96;

    private StrayDriftGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "drift_joins_village", -90_000, 12, StrayDriftGameTests::joinsVillage);
        register(event, "drift_skips_full", -92_000, 26, StrayDriftGameTests::skipsFull);
        register(event, "drift_skips_board", -94_000, 12, StrayDriftGameTests::skipsBoard);
        register(event, "drift_not_owned_or_pending", -96_000, 16, StrayDriftGameTests::notOwnedOrPending);
        register(event, "drift_range_zero", -98_000, 12, StrayDriftGameTests::rangeZero);
        register(event, "drift_loose_path", -100_000, 16, StrayDriftGameTests::loosePath);
    }

    private static void register(RegisterGameTestsEvent event, String name, int x, int chunksX, Consumer<Arena> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 30_000, 1, true), helper -> {
                    Arena arena = new Arena(helper, x, chunksX);
                    helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(arena.ready()), "chunks tick"))
                            .thenExecute(() -> arena.guarded(() -> {
                                arena.start();
                                body.accept(arena);
                            }));
                }));
    }

    /**
     * A strip of forced chunks along +x from the centre (entity-ticking before the body runs, so far guards really
     * tick), far from every other test. Saves and restores the config values the tests change, removes its
     * settlements and guards and releases the chunks in every exit path (success, a failed check, a missed deadline).
     */
    private static final class Arena {
        /**
         * Chunks on either side of the straight line. A drifting stray strays up to about 50 blocks from it, and beyond the forced
         * chunks it would stand still for good.
         */
        private static final int WIDTH = 5;
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos centre;
        private final int chunksX;
        private final List<Entity> spawned = new ArrayList<>();
        private final List<UUID> settlements = new ArrayList<>();
        private int scanBefore;
        private int rangeBefore;
        private int capBefore;
        private boolean started;
        private boolean released;

        Arena(GameTestHelper helper, int x, int chunksX) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.chunksX = chunksX;
            BlockPos origin = helper.absolutePos(BlockPos.ZERO).offset(x, 0, Z);
            this.centre = new BlockPos(origin.getX(), 64, origin.getZ());
            forceChunks(true);
        }

        private void forceChunks(boolean forced) {
            int cx = centre.getX() >> 4;
            int cz = centre.getZ() >> 4;
            for (int x = -1; x <= chunksX; x++) for (int z = -WIDTH; z <= WIDTH; z++) level.setChunkForced(cx + x, cz + z, forced);
        }

        boolean ready() {
            int cx = centre.getX() >> 4;
            int cz = centre.getZ() >> 4;
            for (int x = -1; x <= chunksX; x++) {
                for (int z = -WIDTH; z <= WIDTH; z++) {
                    if (!level.isPositionEntityTicking(new BlockPos(((cx + x) << 4) + 8, centre.getY(), ((cz + z) << 4) + 8))) return false;
                }
            }
            return true;
        }

        /** Saves the config and makes strays look every second. */
        void start() {
            scanBefore = GarrisonConfig.STRAY_SCAN_TICKS.get();
            rangeBefore = GarrisonConfig.STRAY_VILLAGE_RANGE.get();
            capBefore = GarrisonConfig.OUTPOST_MAX_GUARDS.get();
            started = true;
            GarrisonConfig.STRAY_SCAN_TICKS.set(20);
            GarrisonConfig.STRAY_VILLAGE_RANGE.set(512);
        }

        BlockPos ground(int x, int z) {
            return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, centre.offset(x, 0, z));
        }

        GarrisonData data() {
            return GarrisonData.get(level.getServer());
        }

        Settlement settlement(SettlementKind kind, int x) {
            Settlement s = TestLand.settlement(level, kind, ground(x, 0), 1);
            settlements.add(s.id());
            return s;
        }

        Guard guard(BlockPos pos, GuardDuty duty) {
            Guard guard = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
            guard.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            guard.setPersistenceRequired();
            guard.setData(ModAttachments.GUARD_DUTY, duty);
            level.addFreshEntity(guard);
            spawned.add(guard);
            return guard;
        }

        void guarded(Runnable body) {
            try {
                body.run();
            } catch (RuntimeException | Error e) {
                release();
                throw e;
            }
        }

        void later(int ticks, Runnable body) {
            helper.runAfterDelay(ticks, () -> guarded(body));
        }

        /** Polls every 10 ticks until {@code condition} holds, then runs {@code then}; fails after {@code maxTicks}. */
        void waitFor(BooleanSupplier condition, int maxTicks, String message, Runnable then) {
            poll(condition, level.getGameTime() + maxTicks, message, then);
        }

        private void poll(BooleanSupplier condition, long deadline, String message, Runnable then) {
            later(10, () -> {
                if (condition.getAsBoolean()) then.run();
                else if (level.getGameTime() >= deadline) check(false, message + "; " + state());
                else poll(condition, deadline, message, then);
            });
        }

        /** Where the guards are now and what they do, for a missed deadline. */
        private String state() {
            StringBuilder s = new StringBuilder();
            for (Entity e : spawned) {
                if (!(e instanceof Guard g)) continue;
                s.append("guard at ").append(g.blockPosition().subtract(centre)).append(" alive ").append(g.isAlive())
                        .append(" ticking ").append(level.isPositionEntityTicking(g.blockPosition())).append(" target ").append(g.getTarget())
                        .append(" village ").append(target(g)).append(" waypoints ")
                        .append(StrayDriftGoal.of(g).map(d -> d.waypoints().size()).orElse(-1)).append("; ");
            }
            return s.toString();
        }

        void check(boolean condition, String message) {
            helper.assertTrue(condition, message);
        }

        void finish() {
            release();
            helper.succeed();
        }

        private void release() {
            if (released) return;
            released = true;
            if (started) {
                GarrisonConfig.STRAY_SCAN_TICKS.set(scanBefore);
                GarrisonConfig.STRAY_VILLAGE_RANGE.set(rangeBefore);
                GarrisonConfig.OUTPOST_MAX_GUARDS.set(capBefore);
            }
            spawned.forEach(Entity::discard);
            settlements.forEach(id -> data().removeSettlement(id));
            forceChunks(false);
        }
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    /** An unowned member of {@code s} with a home at its centre, its kind as the drift join leaves it. */
    private static boolean villageMemberOf(Arena a, Guard guard, Settlement s) {
        GuardDuty d = duty(guard);
        return Authority.kindOf(a.data(), d) == GuardKind.VILLAGE && d.membership().settlement().equals(Optional.of(s.id()))
                && d.owner().isEmpty() && d.role() == GuardRole.HOME
                && d.home().equals(Optional.of(GlobalPos.of(s.dimension(), s.center())));
    }

    private static boolean onRoster(Arena a, Guard guard, Settlement s) {
        return a.data().members(s.id()).stream().anyMatch(e -> e.guard().equals(guard.getUUID()));
    }

    private static boolean isStray(Arena a, Guard guard) {
        return Authority.kindOf(a.data(), duty(guard)) == GuardKind.STRAY;
    }

    private static Optional<UUID> target(Guard guard) {
        return StrayDriftGoal.of(guard).flatMap(StrayDriftGoal::target);
    }

    // ---- tests ----------------------------------------------------------------------------------------------

    /** A stray 40 blocks outside a village with room walks there and joins it as an unowned member, on the roster. */
    private static void joinsVillage(Arena a) {
        Settlement s = a.settlement(SettlementKind.VILLAGE, 0);
        Guard stray = a.guard(a.ground(RADIUS + 40, 0), GuardDuty.UNASSIGNED);
        a.waitFor(() -> villageMemberOf(a, stray, s), 4000, "the stray joins the village, at " + stray.blockPosition(), () -> {
            a.check(a.data().zoneAt(a.level.dimension(), stray.blockPosition(), s.id()) == Zone.INSIDE, "joined on arrival, in a claimed chunk");
            a.waitFor(() -> onRoster(a, stray, s), 400, "the joined stray is on the village roster", a::finish);
        });
    }

    /** The nearest village is full: the stray never joins it and drifts on to a village with room further away. */
    private static void skipsFull(Arena a) {
        Settlement full = a.settlement(SettlementKind.VILLAGE, 0);
        Settlement room = a.settlement(SettlementKind.VILLAGE, 320);
        Guard member = a.guard(a.ground(2, 2), GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(full.id(), 1L))
                .withRole(GuardRole.HOME).withHome(Optional.of(GlobalPos.of(full.dimension(), full.center()))));
        a.waitFor(() -> Caps.members(a.data(), full) == 1, 400, "the member is on the roster", () -> {
            // Cap 1: the first village is full, the second (no members) has room.
            GarrisonConfig.OUTPOST_MAX_GUARDS.set(1);
            a.check(!Caps.settlementRoom(a.data(), full) && Caps.settlementRoom(a.data(), room), "one full, one with room");
            // 140 from the full village, 180 from the one with room.
            Guard stray = a.guard(a.ground(140, 0), GuardDuty.UNASSIGNED);
            a.waitFor(() -> {
                a.check(!duty(stray).membership().settlement().equals(Optional.of(full.id())), "the stray never joins the full village");
                target(stray).ifPresent(t -> a.check(!t.equals(full.id()), "the full village is never a target"));
                return villageMemberOf(a, stray, room);
            }, 6000, "the stray joins the village with room, at " + stray.blockPosition(), () -> {
                a.check(Caps.members(a.data(), full) == 1, "the full village kept its one member " + member.getUUID());
                a.finish();
            });
        });
    }

    /** Only a board settlement nearby: it is not a drift target, the stray stays a stray. */
    private static void skipsBoard(Arena a) {
        Settlement board = a.settlement(SettlementKind.BOARD, 0);
        Guard stray = a.guard(a.ground(RADIUS + 40, 0), GuardDuty.UNASSIGNED);
        Guard inside = a.guard(a.ground(20, 0), GuardDuty.UNASSIGNED);
        a.later(400, () -> {
            a.check(isStray(a, stray) && isStray(a, inside), "strays stay strays next to a board settlement");
            a.check(target(stray).isEmpty() && target(inside).isEmpty(), "no drift target");
            a.check(Caps.members(a.data(), board) == 0, "the board settlement got no members");
            a.finish();
        });
    }

    /** A personal guard and a pending village guard never drift; a plain stray next to them does. */
    private static void notOwnedOrPending(Arena a) {
        Settlement s = a.settlement(SettlementKind.VILLAGE, 0);
        Guard control = a.guard(a.ground(RADIUS + 40, 0), GuardDuty.UNASSIGNED);
        // Far enough out that base mod strolls do not bring the pending guard into the radius (its own join rule).
        Guard personal = a.guard(a.ground(220, 4), GuardDuty.UNASSIGNED.withCommander(Optional.of(UUID.randomUUID())));
        Guard pending = a.guard(a.ground(220, -4), GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE));
        a.waitFor(() -> villageMemberOf(a, control, s), 4000, "the control stray joins the village", () -> a.later(200, () -> {
            a.check(Authority.kindOf(a.data(), duty(personal)) == GuardKind.PERSONAL, "the personal guard stays personal");
            a.check(duty(pending).membership().pendingVillage() && !duty(pending).membership().isMember(), "the pending guard stays pending");
            a.check(target(personal).isEmpty() && target(pending).isEmpty(), "neither has a drift target");
            a.check(!onRoster(a, personal, s) && !onRoster(a, pending, s), "neither is on the village roster");
            a.finish();
        }));
    }

    /** strayVillageRange 0 turns drifting off, also for a stray standing inside the village. */
    private static void rangeZero(Arena a) {
        GarrisonConfig.STRAY_VILLAGE_RANGE.set(0);
        Settlement s = a.settlement(SettlementKind.VILLAGE, 0);
        Guard stray = a.guard(a.ground(RADIUS + 40, 0), GuardDuty.UNASSIGNED);
        Guard inside = a.guard(a.ground(20, 0), GuardDuty.UNASSIGNED);
        a.later(400, () -> {
            a.check(isStray(a, stray) && isStray(a, inside), "no stray joins with range 0");
            a.check(target(stray).isEmpty(), "no drift target with range 0");
            a.check(Caps.members(a.data(), s) == 0, "the village got no members");
            a.finish();
        });
    }

    /** The waypoints are not all on the straight line from the start to the centre: the drift is loose. */
    private static void loosePath(Arena a) {
        Settlement s = a.settlement(SettlementKind.VILLAGE, 0);
        BlockPos start = a.ground(RADIUS + 100, 0);
        Guard stray = a.guard(start, GuardDuty.UNASSIGNED);
        a.waitFor(() -> StrayDriftGoal.of(stray).map(g -> g.waypoints().size()).orElse(0) >= 4 || !isStray(a, stray), 4000,
                "the stray picks waypoints", () -> {
                    List<BlockPos> points = StrayDriftGoal.of(stray).orElseThrow().waypoints();
                    a.check(points.size() >= 4, "at least 4 waypoints before arriving, got " + points);
                    // The line runs along x (start and centre share z), so |dz| is the distance from it.
                    double widest = points.stream().mapToDouble(p -> Math.abs(p.getZ() - s.center().getZ())).max().orElse(0);
                    a.check(widest > 1.5, "waypoints spread off the straight line, widest " + widest + ": " + points);
                    a.finish();
                });
    }
}
