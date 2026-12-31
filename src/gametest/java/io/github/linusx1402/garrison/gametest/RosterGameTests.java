package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Phase 3 saved roster (M3a-S2): entries follow orders, movement, death and unloading; stale entries are pruned. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RosterGameTests {
    private static int arenas;

    private RosterGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "roster_claim_and_order", RosterGameTests::claimAndOrder);
        register(event, "roster_periodic_position", RosterGameTests::periodicPosition);
        register(event, "roster_death_removes", RosterGameTests::deathRemoves);
        register(event, "roster_unload_keeps_and_prunes", RosterGameTests::unloadKeepsAndPrunes);
    }

    // Each test has its own environment, so the one that changes rosterUpdateTicks runs in its own batch.
    private static void register(RegisterGameTestsEvent event, String name, Consumer<Arena> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 20_400, 1, true), helper -> {
                    Arena arena = new Arena(helper);
                    helper.startSequence().thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(arena.ready()), "chunks tick"))
                            .thenExecute(() -> arena.guarded(() -> body.accept(arena)));
                }));
    }

    /** Forced chunks around a spot far from every other test (z -108 000 band). */
    private static final class Arena {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos corner;
        private final List<Entity> spawned = new ArrayList<>();
        private final List<Runnable> cleanups = new ArrayList<>();
        private boolean released;

        Arena(GameTestHelper helper) {
            this.helper = helper;
            this.level = helper.getLevel();
            BlockPos origin = helper.absolutePos(BlockPos.ZERO).offset(-90_000 - 2000 * arenas++, 0, -108_000);
            this.corner = new BlockPos(origin.getX(), 64, origin.getZ());
            forceChunks(true);
        }

        private void forceChunks(boolean forced) {
            int cx = corner.getX() >> 4;
            int cz = corner.getZ() >> 4;
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.setChunkForced(cx + x, cz + z, forced);
        }

        /** All nine chunks: an entity added to a chunk that is not loaded yet is not tracked, so getEntity misses it. */
        boolean ready() {
            for (int x = -16; x <= 16; x += 16) {
                for (int z = -16; z <= 16; z += 16) if (!level.isPositionEntityTicking(corner.offset(x, 0, z))) return false;
            }
            return true;
        }

        BlockPos ground(int x, int z) {
            return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, corner.offset(x, 0, z));
        }

        GarrisonData data() {
            return GarrisonData.get(level.getServer());
        }

        Guard guard(BlockPos pos, boolean noAi) {
            Guard guard = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
            guard.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
            guard.setPersistenceRequired();
            guard.setNoAi(noAi);
            level.addFreshEntity(guard);
            spawned.add(guard);
            return guard;
        }

        ServerPlayer rankedPlayer(BlockPos near) {
            ServerPlayer player = helper.makeMockServerPlayerInLevel();
            player.setPos(near.getX() + 1.5, near.getY(), near.getZ() + 0.5);
            data().updateStanding(player.getUUID(), s -> s.withCommander(true));
            return player;
        }

        void onRelease(Runnable cleanup) {
            cleanups.add(cleanup);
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
            cleanups.forEach(Runnable::run);
            spawned.forEach(Entity::discard);
            forceChunks(false);
        }
    }

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    /** Makes {@code player} the guard's owner, as recruiting will (M3b-S1: orders no longer claim a guard). */
    private static Guard own(ServerPlayer player, Guard guard) {
        GuardDuties.set(guard, duty(guard).withCommander(Optional.of(player.getUUID())));
        return guard;
    }

    /** A claimed guard is listed at once with its order; an unclaimed one is on no roster; an order updates at once. */
    private static void claimAndOrder(Arena a) {
        BlockPos at = a.ground(4, 0);
        Guard claimed = a.guard(at, true);
        Guard free = a.guard(a.ground(8, 0), true);
        ServerPlayer player = a.rankedPlayer(at);

        a.check(a.data().rosterEntry(claimed.getUUID()).isEmpty(), "an unclaimed guard starts on no roster");
        a.check(GuardOrders.stay(player, own(player, claimed)).success(), "the owner orders the guard (M3b-S1: orders no longer claim, so it is owned first, as a recruit is)");
        List<RosterEntry> personal = a.data().personalGuards(player.getUUID());
        a.check(personal.size() == 1 && personal.getFirst().guard().equals(claimed.getUUID()),
                "the claimed guard is a personal guard right after the order: " + personal);
        a.check(personal.getFirst().role() == GuardRole.STAY, "with role STAY: " + personal.getFirst());
        a.check(personal.getFirst().owner().equals(Optional.of(player.getUUID())), "owned by the player");
        a.check(a.data().ownedGuards(player.getUUID()).equals(personal), "owned = personal while it is a member of nothing");
        a.check(a.data().rosterEntry(free.getUUID()).isEmpty(), "the unclaimed guard is on no roster");

        a.check(GuardOrders.cancelStay(player, claimed).success(), "a second order");
        a.check(a.data().rosterEntry(claimed.getUUID()).map(RosterEntry::role).equals(Optional.of(GuardRole.HOME)),
                "the order changed the entry at once: " + a.data().rosterEntry(claimed.getUUID()));

        // The one write path: a duty set through GuardDuties is on the roster before the next tick.
        GuardDuties.set(claimed, duty(claimed).withRole(GuardRole.STAY));
        a.check(a.data().rosterEntry(claimed.getUUID()).map(RosterEntry::role).equals(Optional.of(GuardRole.STAY)),
                "GuardDuties.set updates the roster at once");
        // Losing the owner makes it a stray: off the roster.
        GuardDuties.set(claimed, duty(claimed).withCommander(Optional.empty()));
        a.check(a.data().rosterEntry(claimed.getUUID()).isEmpty(), "a stray is on no roster");
        a.later(3, () -> {
            a.check(a.data().rosterEntry(free.getUUID()).isEmpty(), "still no entry for the unclaimed guard after ticks");
            a.finish();
        });
    }

    /** With rosterUpdateTicks 20, a moved guard's last position is saved within 40 ticks. */
    private static void periodicPosition(Arena a) {
        int before = GarrisonConfig.ROSTER_UPDATE_TICKS.get();
        GarrisonConfig.ROSTER_UPDATE_TICKS.set(20);
        a.onRelease(() -> GarrisonConfig.ROSTER_UPDATE_TICKS.set(before));
        BlockPos at = a.ground(4, 4);
        Guard guard = a.guard(at, true);
        ServerPlayer player = a.rankedPlayer(at);
        a.check(GuardOrders.stay(player, own(player, guard)).success(), "owned and ordered");
        BlockPos moved = a.ground(12, 4);
        guard.setPos(moved.getX() + 0.5, moved.getY(), moved.getZ() + 0.5);
        GlobalPos expected = GlobalPos.of(a.level.dimension(), guard.blockPosition());
        a.check(!a.data().rosterEntry(guard.getUUID()).orElseThrow().lastPos().equals(expected), "not updated yet");
        long movedAt = Rosters.now(a.level.getServer());
        a.later(40, () -> {
            RosterEntry entry = a.data().rosterEntry(guard.getUUID()).orElseThrow();
            a.check(entry.lastPos().equals(expected), "last position saved within 40 ticks: " + entry.lastPos() + " vs " + expected);
            a.check(entry.lastSeen() > movedAt, "last seen moved on: " + entry.lastSeen() + " vs " + movedAt);
            a.finish();
        });
    }

    /** Killing a guard takes it off the roster. */
    private static void deathRemoves(Arena a) {
        BlockPos at = a.ground(4, -4);
        Guard guard = a.guard(at, true);
        ServerPlayer player = a.rankedPlayer(at);
        a.check(GuardOrders.stay(player, own(player, guard)).success(), "owned and ordered");
        a.check(a.data().rosterEntry(guard.getUUID()).isPresent(), "listed");
        guard.kill(a.level);
        a.check(a.data().rosterEntry(guard.getUUID()).isEmpty(), "removed on death at once");
        // During the death animation the guard still ticks: it must not be listed again.
        a.later(10, () -> {
            a.check(a.data().rosterEntry(guard.getUUID()).isEmpty(), "still removed after the death animation ticks");
            a.finish();
        });
    }

    /** An unloaded guard keeps its entry with its last position, is not found as loaded, and is pruned when stale. */
    private static void unloadKeepsAndPrunes(Arena a) {
        BlockPos at = a.ground(-6, 0);
        Guard gone = a.guard(at, true);
        Guard stays = a.guard(a.ground(-10, 0), true);
        ServerPlayer player = a.rankedPlayer(at);
        a.check(GuardOrders.stay(player, own(player, gone)).success() && GuardOrders.stay(player, own(player, stays)).success(), "both owned and ordered");
        BlockPos moved = a.ground(-6, 6);
        gone.setPos(moved.getX() + 0.5, moved.getY(), moved.getZ() + 0.5);
        GlobalPos last = GlobalPos.of(a.level.dimension(), gone.blockPosition());

        // The real unload path: the chunk unload removes the entity with this reason (saved to the chunk, not destroyed).
        gone.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        RosterEntry kept = a.data().rosterEntry(gone.getUUID()).orElseThrow(() -> new AssertionError("an unloaded guard keeps its entry"));
        a.check(kept.lastPos().equals(last), "with its last position: " + kept.lastPos() + " vs " + last);
        a.check(RosterLookup.loaded(a.level.getServer(), kept).isEmpty(), "the lookup finds no loaded guard");
        RosterEntry here = a.data().rosterEntry(stays.getUUID()).orElseThrow();
        a.check(RosterLookup.loaded(a.level.getServer(), here).filter(g -> g == stays).isPresent(), "the lookup finds the loaded one");

        long now = Rosters.now(a.level.getServer()) + 5;
        int forgotten = a.data().pruneRoster(now, 1, uuid -> Rosters.loaded(a.level.getServer(), uuid));
        a.check(forgotten >= 1, "at least the unloaded guard is forgotten: " + forgotten);
        a.check(a.data().rosterEntry(gone.getUUID()).isEmpty(), "stale and unloaded: forgotten");
        a.check(a.data().rosterEntry(stays.getUUID()).isPresent(), "stale but loaded: kept");
        a.finish();
    }
}
