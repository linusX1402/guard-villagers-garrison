package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.FollowStates;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.FollowState;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.registry.ModBlocks;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Phase 4 (M4-S1): the follow state of a guard for one viewer, the source of the Follow / Unfollow toggle. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class FollowStateGameTests {
    private static final int Z = -160_000;

    private FollowStateGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "follow_state_none_following_other", 200, 0, Z, FollowStateGameTests::noneAndOther);
        M3aArena.register(event, "follow_state_following_you", 200, 2_000, Z, FollowStateGameTests::followingYou);
        M3aArena.register(event, "follow_state_holding_for_you", 200, 4_000, Z, FollowStateGameTests::holdingForYou);
        M3aArena.register(event, "follow_state_in_both_snapshots", 200, 6_000, Z, FollowStateGameTests::bothSnapshots);
    }

    private static Guard guard(M3aArena a, BlockPos pos, GuardDuty duty) {
        Guard guard = a.guard(pos, duty, true);
        Rosters.update(guard);
        return guard;
    }

    private static void noneAndOther(M3aArena a) {
        ServerPlayer viewer = a.player(a.ground(1, 1), false);
        ServerPlayer other = a.player(a.ground(2, 1), false);
        Guard guard = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID())));
        a.check(FollowStates.of(guard, viewer) == FollowState.NONE, "not following: NONE, was " + FollowStates.of(guard, viewer));
        guard.setFollowing(true);
        guard.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY,
                M3aArena.duty(guard).withLeader(Optional.of(other.getUUID())));
        a.check(FollowStates.of(guard, viewer) == FollowState.FOLLOWING_OTHER, "led by another player: FOLLOWING_OTHER, was " + FollowStates.of(guard, viewer));
        a.check(FollowStates.of(guard, other) == FollowState.FOLLOWING_YOU, "the leader sees FOLLOWING_YOU, was " + FollowStates.of(guard, other));
        a.finish();
    }

    private static void followingYou(M3aArena a) {
        ServerPlayer viewer = a.player(a.ground(1, 1), true);
        Guard guard = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID())));
        a.check(GuardOrders.follow(viewer, guard).success(), "follow accepted");
        a.check(FollowStates.of(guard, viewer) == FollowState.FOLLOWING_YOU, "after follow: FOLLOWING_YOU, was " + FollowStates.of(guard, viewer));
        a.check(GuardOrders.stopFollowing(viewer, guard).success(), "unfollow accepted");
        a.check(FollowStates.of(guard, viewer) == FollowState.NONE, "after unfollow: NONE, was " + FollowStates.of(guard, viewer));
        a.finish();
    }

    /**
     * The harness has one level, so the hold is reached with a leader UUID that is not in the guard's level: the guard
     * follows a UUID nobody is online as, and a viewer with that UUID (a mock player) sees HOLDING_FOR_YOU. A mock player
     * made by the harness is not in the level's player list, so this needs no second level.
     */
    private static void holdingForYou(M3aArena a) {
        ServerPlayer viewer = a.player(a.ground(1, 1), false);
        Guard guard = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID())));
        guard.setFollowing(true);
        guard.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY,
                M3aArena.duty(guard).withLeader(Optional.of(viewer.getUUID())));
        boolean present = a.level.getPlayerByUUID(viewer.getUUID()) != null;
        FollowState expected = present ? FollowState.FOLLOWING_YOU : FollowState.HOLDING_FOR_YOU;
        a.check(FollowStates.of(guard, viewer) == expected, "leader present=" + present + ": " + expected + ", was " + FollowStates.of(guard, viewer));
        // A leader that is certainly not in the level.
        guard.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY,
                M3aArena.duty(guard).withLeader(Optional.of(java.util.UUID.randomUUID())));
        a.check(io.github.linusx1402.garrison.ai.DutyState.isHoldingForLeader(guard), "a leader nobody is online as: the guard holds");
        a.finish();
    }

    private static void bothSnapshots(M3aArena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0), 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        BlockPos boardPos = a.ground(0, 0);
        a.level.setBlock(boardPos, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        a.data().bind(a.level.dimension(), boardPos, s.id());
        a.onRelease(() -> a.level.removeBlock(boardPos, false));
        ServerPlayer viewer = a.player(a.ground(1, 1), true);
        Guard guard = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID())));
        a.check(GuardOrders.follow(viewer, guard).success(), "follow accepted");

        BoardSnapshot board = SnapshotFactory.board(viewer, a.level, s, boardPos);
        GuardEntry onBoard = board.guards().stream().filter(e -> e.entityId() == guard.getId()).findFirst()
                .orElseThrow(() -> new AssertionError("guard listed on the board"));
        FollowState viaOrders = SnapshotFactory.orders(viewer, guard).guard().status().follow().state();
        a.check(onBoard.status().follow().state() == FollowState.FOLLOWING_YOU, "board snapshot: " + onBoard.status().follow());
        a.check(viaOrders == FollowState.FOLLOWING_YOU, "orders snapshot: " + viaOrders);
        a.finish();
    }
}
