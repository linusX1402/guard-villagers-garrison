package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.network.GuardStatus.MoveOffer;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.MoveRules;
import io.github.linusx1402.garrison.rules.SettlementCaps;
import io.github.linusx1402.garrison.settlement.Caps;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Moving an owned guard into or out of a settlement at its board (spec Phase 3, "Personal guards and strays"). Only the
 * owner moves a guard (trust is not enough) and no rank is needed. The guard stays owned either way. The checks run in
 * the order of {@link MoveRules}, here and in the board snapshot alike; the server checks again at the moment of the move.
 */
public final class Moving {
    private Moving() {}

    /**
     * True when the personal guard counts as "near the board": within {@link NetLimits#ORDERS_REACH} of the board (the range
     * in which the board lists the viewer's own guards), or on the owner's personal roster and loaded in the board's level.
     */
    static boolean near(GarrisonData data, ServerPlayer owner, Guard guard, ServerLevel level, BlockPos board) {
        if (guard.level() != level) return false;
        if (guard.distanceToSqr(board.getX() + 0.5, board.getY() + 0.5, board.getZ() + 0.5) <= NetLimits.ORDERS_REACH * NetLimits.ORDERS_REACH) {
            return true;
        }
        return data.personalGuards(owner.getUUID()).stream().anyMatch(e -> e.guard().equals(guard.getUUID()));
    }

    private static boolean ownedBy(GuardDuty duty, ServerPlayer player) {
        return duty.owner().filter(player.getUUID()::equals).isPresent();
    }

    /**
     * The board card for one of the viewer's own guards: IN for a personal guard, OUT for an owned member of the board's
     * settlement, {@link MoveOffer#NONE} for anything else (another player's guard, a village guard, a stray, a member of
     * another settlement).
     */
    public static MoveOffer offer(ServerPlayer viewer, Guard guard, ServerLevel level, BlockPos board, Settlement settlement) {
        if (!GuardOrders.loaded(guard) || guard.level() != level) return MoveOffer.NONE;
        GarrisonData data = GarrisonData.get(level.getServer());
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        if (!ownedBy(duty, viewer)) return MoveOffer.NONE;
        GuardKind kind = Authority.kindOf(data, duty);
        if (kind == GuardKind.PERSONAL) {
            int members = Caps.members(data, settlement);
            int cap = SettlementCaps.capFor(data, settlement);
            // A pair moves together, so the card counts a place for the other rider too.
            if (Seats.pairOf(guard).isPresent()) members++;
            return new MoveOffer(MoveRules.Kind.IN, MoveRules.moveIn(Authority.mayUseGuardSlots(viewer, settlement.id()),
                    near(data, viewer, guard, level, board), members, cap), members, cap);
        }
        if (kind == GuardKind.SETTLEMENT_OWNED && Memberships.isMemberOf(duty, settlement.id())) {
            int personal = Caps.personal(data, viewer.getUUID());
            int cap = SettlementCaps.personalCap();
            personal += extraSlots(guard, duty);
            return new MoveOffer(MoveRules.Kind.OUT, MoveRules.moveOut(personal, cap), personal, cap);
        }
        return MoveOffer.NONE;
    }

    /**
     * The Take out card at the guard itself: OUT for a member of a settlement the viewer may take out (its own player,
     * or a manager with {@code managersMayRemoveGuards}), the slot count being that of the guard's OWN player;
     * {@link MoveOffer#NONE} otherwise.
     */
    public static MoveOffer takeOutOffer(ServerPlayer viewer, Guard guard, GarrisonData data) {
        if (!GuardOrders.loaded(guard)) return MoveOffer.NONE;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        if (Authority.kindOf(data, duty) != GuardKind.SETTLEMENT_OWNED || Memberships.settlementOf(data, duty).isEmpty()
                || !Authority.mayTakeOut(viewer, guard)) {
            return MoveOffer.NONE;
        }
        int personal = Caps.personal(data, duty.owner().orElseThrow()) + extraSlots(guard, duty);
        int cap = SettlementCaps.personalCap();
        return new MoveOffer(MoveRules.Kind.OUT, MoveRules.moveOut(personal, cap), personal, cap);
    }

    /**
     * Moves the sender's own personal guard into the board's settlement. In one duty write it joins (member since now,
     * still owned, origin unchanged), loses role, home, territory, post, route and leader, and stops following; the usual
     * member adoption then sends it HOME to the settlement's centre. A refusal changes nothing.
     */
    public static GuardOrders.Result moveIn(ServerPlayer player, Guard guard, ServerLevel level, BlockPos board, Settlement settlement) {
        Optional<Guard> partner = Seats.pairOf(guard);
        if (partner.isEmpty()) return moveIn(player, guard, level, board, settlement, 0, true);
        // Two guards on one mount move together: both are checked completely (with a place for the other), then both move.
        GuardOrders.Result mine = moveIn(player, guard, level, board, settlement, 1, false);
        if (!mine.success()) return mine;
        GuardOrders.Result other = moveIn(player, partner.get(), level, board, settlement, 1, false);
        if (!other.success()) return other;
        moveIn(player, guard, level, board, settlement, 0, true);
        return moveIn(player, partner.get(), level, board, settlement, 0, true);
    }

    /** {@code extra}: places the other rider of a pair needs as well; {@code apply} false only checks. */
    private static GuardOrders.Result moveIn(ServerPlayer player, Guard guard, ServerLevel level, BlockPos board,
                                             Settlement settlement, int extra, boolean apply) {
        if (!GuardOrders.loaded(guard) || guard.level() != level) return GuardOrders.Result.refuse("unavailable");
        GarrisonData data = GarrisonData.get(level.getServer());
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        if (Authority.kindOf(data, before) != GuardKind.PERSONAL) return GuardOrders.Result.refuse("move_not_personal");
        if (!ownedBy(before, player)) return GuardOrders.Result.refuse("move_not_owner");
        int members = Caps.members(data, settlement) + extra;
        int cap = SettlementCaps.capFor(data, settlement);
        switch (MoveRules.moveIn(Authority.mayUseGuardSlots(player, settlement.id()), near(data, player, guard, level, board), members, cap)) {
            case NOT_MANAGER -> {
                return GuardOrders.Result.refuse("move_not_manager", data.name(settlement.id()));
            }
            case TOO_FAR -> {
                return GuardOrders.Result.refuse("move_too_far");
            }
            case FULL -> {
                return GuardOrders.Result.refuse(extra > 0 ? "move_full_pair" : "move_full", data.name(settlement.id()), members - extra, cap);
            }
            default -> {}
        }
        if (!apply) return GuardOrders.Result.OK;
        guard.setFollowing(false);
        guard.setPatrolling(false);
        DutyState.of(guard).orderGiven();
        GuardDuty next = before.withRole(GuardRole.UNASSIGNED).withHome(Optional.empty()).withLeader(Optional.empty())
                .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty());
        GuardDuties.set(guard, Memberships.joined(next, settlement.id(), Rosters.now(level.getServer())));
        return GuardOrders.Result.OK;
    }

    /**
     * Takes a member of the board's settlement out: it becomes a personal guard of ITS OWN player (origin unchanged) and
     * waits where it stands (role STAY, home there) with no territory, post, route or leader. The guard's own player may
     * always do it; a manager only with {@code managersMayRemoveGuards}, and then the guard needs a free personal slot
     * of its own player, never of the clicker. A refusal changes nothing.
     */
    public static GuardOrders.Result moveOut(ServerPlayer player, Guard guard, ServerLevel level, Settlement settlement) {
        Optional<Guard> partner = Seats.pairOf(guard);
        if (partner.isEmpty()) return moveOut(player, guard, level, settlement, 0, true);
        // Each guard goes back to its own player: only a pair of one player needs two of his slots.
        int extra = extraSlots(guard, guard.getData(ModAttachments.GUARD_DUTY));
        GuardOrders.Result mine = moveOut(player, guard, level, settlement, extra, false);
        if (!mine.success()) return mine;
        GuardOrders.Result other = moveOut(player, partner.get(), level, settlement, extra, false);
        if (!other.success()) return other;
        moveOut(player, guard, level, settlement, 0, true);
        return moveOut(player, partner.get(), level, settlement, 0, true);
    }

    /** Slots the guard's own player needs for the other rider of a pair: 1 if that one is his too, else 0. */
    private static int extraSlots(Guard guard, GuardDuty duty) {
        return Seats.pairOf(guard).filter(other -> other.getData(ModAttachments.GUARD_DUTY).owner().equals(duty.owner())).isPresent() ? 1 : 0;
    }

    private static GuardOrders.Result moveOut(ServerPlayer player, Guard guard, ServerLevel level, Settlement settlement,
                                              int extra, boolean apply) {
        if (!GuardOrders.loaded(guard) || guard.level() != level) return GuardOrders.Result.refuse("unavailable");
        GarrisonData data = GarrisonData.get(level.getServer());
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        if (Authority.kindOf(data, before) != GuardKind.SETTLEMENT_OWNED || !Memberships.isMemberOf(before, settlement.id())) {
            return GuardOrders.Result.refuse("move_not_member");
        }
        if (!Authority.mayTakeOut(player, guard)) return GuardOrders.Result.refuse("move_not_owner");
        java.util.UUID guardOwner = before.owner().orElseThrow();
        int personal = Caps.personal(data, guardOwner);
        int cap = SettlementCaps.personalCap();
        if (MoveRules.moveOut(personal + extra, cap) != MoveRules.Reason.OK) {
            return GuardOrders.Result.refuse(extra > 0 ? "move_slot_pair" : "move_slot", personal, cap);
        }
        if (!apply) return GuardOrders.Result.OK;
        guard.setFollowing(false);
        guard.setPatrolling(false);
        DutyState.of(guard).orderGiven();
        GlobalPos here = GlobalPos.of(level.dimension(),
                Homes.groundSpot(guard).orElseGet(() -> guard.blockPosition().immutable()));
        GuardDuty next = before.withRole(GuardRole.STAY).withHeldHome(Optional.empty()).withHome(Optional.of(here)).withLeader(Optional.empty())
                .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty());
        GuardDuties.set(guard, Memberships.left(next));
        return GuardOrders.Result.OK;
    }
}
