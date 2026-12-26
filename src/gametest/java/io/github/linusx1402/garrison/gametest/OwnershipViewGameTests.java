package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.equine.Horse;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.BoardSnapshot;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.GuardStatus;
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

/**
 * Phase 3 ownership display (M3b-S4): what the board and Guard Orders snapshots say about a guard's owner, settlement and
 * origin, and the member and personal counts of the Garrison card. Everything comes from the stored owner.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class OwnershipViewGameTests {
    private static final int Z = -128_000;

    private OwnershipViewGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "ownership_board_snapshot", 100, -90_000, Z, OwnershipViewGameTests::boardSnapshot);
        M3aArena.register(event, "ownership_orders_origin", 100, -92_000, Z, OwnershipViewGameTests::ordersOrigin);
        M3aArena.register(event, "ownership_stray_has_no_owner", 100, -94_000, Z, OwnershipViewGameTests::strayNoOwner);
        M3aArena.register(event, "ownership_members_info", 100, -96_000, Z, OwnershipViewGameTests::membersInfo);
        M3aArena.register(event, "ownership_board_controllable_first", 100, -98_000, Z, OwnershipViewGameTests::controllableFirst);
        M3aArena.register(event, "ownership_mounted_view", 100, -100_000, Z, OwnershipViewGameTests::mountedView);
    }

    private static Settlement settlement(M3aArena a, BlockPos centre) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), centre, 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    private static BlockPos board(M3aArena a, Settlement s, BlockPos pos) {
        a.level.setBlock(pos, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        a.data().bind(a.level.dimension(), pos, s.id());
        a.onRelease(() -> a.level.removeBlock(pos, false));
        return pos;
    }

    private static GuardDuty memberOf(Settlement s) {
        return GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L));
    }

    private static Guard guard(M3aArena a, BlockPos pos, GuardDuty duty) {
        Guard guard = a.guard(pos, duty, true);
        Rosters.update(guard);
        return guard;
    }

    private static GuardEntry entryOf(BoardSnapshot snapshot, Guard guard) {
        return snapshot.guards().stream().filter(e -> e.entityId() == guard.getId()).findFirst()
                .orElseThrow(() -> new AssertionError("guard listed on the board"));
    }

    private static void boardSnapshot(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        Settlement t = settlement(a, new BlockPos(a.corner.getX() + 400, 64, a.corner.getZ()));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        ServerPlayer viewer = a.player(a.ground(1, 1), true); // a trusted player gives orders only with the rank
        ServerPlayer other = a.player(a.ground(2, 1), true);
        a.data().updateStanding(other.getUUID(), st -> st.withTrusted(viewer.getUUID(), true));

        // Recruited from T, then moved into S: owned member of S with origin T.
        Guard moved = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID()))
                .withMembership(Membership.NONE.withOrigin(Optional.of(t.id())).joined(s.id(), 1L)));
        Guard village = guard(a, a.ground(-3, 2), memberOf(s));
        Guard theirs = guard(a, a.ground(4, -2), GuardDuty.UNASSIGNED.withCommander(Optional.of(other.getUUID())));

        BoardSnapshot snap = SnapshotFactory.board(viewer, a.level, s, boardPos);
        GuardStatus.Ownership own = entryOf(snap, moved).status().ownership();
        a.check(own.ownerIsViewer() && own.settlementName().equals(a.data().name(s.id())) && own.originName().equals(a.data().name(t.id())),
                "own owned member of S, recruited from T: " + own);
        a.check(entryOf(snap, moved).status().kind() == GuardKind.SETTLEMENT_OWNED, "kind owned");
        GuardStatus.Ownership vil = entryOf(snap, village).status().ownership();
        a.check(vil.ownerName().isEmpty() && !vil.ownerIsViewer() && vil.settlementName().equals(a.data().name(s.id())) && vil.originName().isEmpty(),
                "village guard: no owner, settlement S, no origin: " + vil);
        GuardEntry theirEntry = entryOf(snap, theirs);
        GuardStatus.Ownership th = theirEntry.status().ownership();
        a.check(!th.ownerIsViewer() && !th.ownerName().isEmpty() && th.ownerName().equals(theirEntry.commanderName())
                && th.settlementName().isEmpty() && th.originName().isEmpty(), "trusted player's personal guard: their name, no settlement: " + th);
        a.finish();
    }

    /** B1-5: the snapshot says whether the guard rides its own mount, and only a personal guard gets the Mount bit. */
    private static void mountedView(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer viewer = a.player(a.ground(1, 1), true);
        Guard personal = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID())));
        Guard village = guard(a, a.ground(-3, 2), memberOf(s));
        Horse horse = EntityTypes.HORSE.create(a.level, EntitySpawnReason.COMMAND);
        horse.setPos(a.ground(3, 2).getX() + 0.5, a.ground(3, 2).getY(), a.ground(3, 2).getZ() + 0.5);
        horse.setNoAi(true);
        a.level.addFreshEntity(horse);
        a.onRelease(horse::discard);
        personal.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));

        a.check(!SnapshotFactory.orders(viewer, personal).guard().status().mounted(), "on foot: mounted=false");
        personal.startRiding(horse, true, true);
        GuardStatus status = SnapshotFactory.orders(viewer, personal).guard().status();
        a.check(status.mounted(), "riding its own horse: mounted=true");
        a.check(CommandPolicy.Order.MOUNT.in(status.orders()), "a personal guard offers the Mount order");
        GuardStatus vil = SnapshotFactory.orders(viewer, village).guard().status();
        a.check(!CommandPolicy.Order.MOUNT.in(vil.orders()) && !vil.mounted(), "a village guard has no Mount bit and is not mounted");
        a.finish();
    }

    private static void ordersOrigin(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer viewer = a.player(a.ground(1, 1), false);
        Guard personal = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID()))
                .withMembership(Membership.NONE.withOrigin(Optional.of(s.id()))));

        GuardStatus.Ownership own = SnapshotFactory.orders(viewer, personal).guard().status().ownership();
        a.check(own.ownerIsViewer() && own.settlementName().isEmpty() && own.originName().equals(a.data().name(s.id())),
                "personal guard recruited from S: no settlement, origin S: " + own);
        String name = a.data().name(s.id());
        a.data().removeSettlement(s.id());
        GuardStatus.Ownership gone = SnapshotFactory.orders(viewer, personal).guard().status().ownership();
        a.check(gone.originName().isEmpty() && gone.settlementName().isEmpty(), "S dissolved: origin empty (was " + name + "): " + gone);
        a.finish();
    }

    private static void strayNoOwner(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        ServerPlayer viewer = a.player(a.ground(1, 1), false);
        // An unowned guard that follows the viewer: the leader is not its owner.
        Guard stray = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED.withLeader(Optional.of(viewer.getUUID())));

        GuardEntry entry = entryOf(SnapshotFactory.board(viewer, a.level, s, boardPos), stray);
        a.check(entry.status().kind() == GuardKind.STRAY, "a following unowned guard is a stray: " + entry.status().kind());
        a.check(entry.status().ownership().ownerName().isEmpty() && !entry.status().ownership().ownerIsViewer() && entry.commanderName().isEmpty(),
                "the leader is not shown as owner: " + entry.status().ownership());
        a.finish();
    }

    private static void membersInfo(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        ServerPlayer viewer = a.player(a.ground(1, 1), false);
        for (int i = 0; i < 3; i++) guard(a, a.ground(3 + i, 2), memberOf(s));
        guard(a, a.ground(-3, -2), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID())));

        int before = GarrisonConfig.SETTLEMENT_GUARD_CAP.get();
        GarrisonConfig.SETTLEMENT_GUARD_CAP.set(2);
        try {
            var info = SnapshotFactory.board(viewer, a.level, s, s.center()).members();
            a.check(info.members() == 3 && info.cap() == 2, "3 members, cap 2: " + info.members() + " / " + info.cap());
            a.check(info.personal().count() == 1 && info.personal().cap() == 8, "personal 1 / 8: " + info.personal());
        } finally {
            GarrisonConfig.SETTLEMENT_GUARD_CAP.set(before);
        }
        a.finish();
    }

    /** B3: guards the viewer may order are listed before ones they may not, whatever their distance to the settlement. */
    private static void controllableFirst(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        BlockPos boardPos = board(a, s, a.ground(0, 0));
        ServerPlayer viewer = a.player(a.ground(1, 1), false);
        Guard stray = guard(a, a.ground(1, 2), GuardDuty.UNASSIGNED);
        Guard village = guard(a, a.ground(-1, 2), memberOf(s));
        Guard own = guard(a, a.ground(8, 8), GuardDuty.UNASSIGNED.withCommander(Optional.of(viewer.getUUID())));

        var guards = SnapshotFactory.board(viewer, a.level, s, boardPos).guards();
        a.check(guards.size() == 3, "all three listed: " + guards.size());
        a.check(guards.get(0).entityId() == own.getId(), "the own guard, far from the centre, is first");
        boolean uncontrollableAfter = guards.stream().skip(1).allMatch(g -> g.status().orders() == 0);
        a.check(uncontrollableAfter, "the guards the viewer cannot order follow");
        a.check(guards.get(2).entityId() == stray.getId() && guards.get(1).entityId() == village.getId(), "village before stray");
        a.finish();
    }
}
