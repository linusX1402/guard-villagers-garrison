package io.github.linusx1402.garrison.command;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.network.GuardStatus.RecruitOffer;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.RecruitRules;
import io.github.linusx1402.garrison.rules.RecruitRules.Reason;
import io.github.linusx1402.garrison.rules.SettlementCaps;
import io.github.linusx1402.garrison.settlement.Caps;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Recruiting a village guard (spec Phase 3, "Village guards"): a player with {@code recruitMinReputation} reputation, a
 * free personal slot and the emeralds makes an unowned member their personal guard. No commander rank is needed. The
 * guard leaves its settlement (only guards of garrison buildings are replaced later, see Replenisher) and remembers it as its origin. Recruiting a stray (spec
 * "Personal guards and strays") needs no reputation: a free personal slot and the flat {@code strayRecruitCost}; the
 * guard has no origin afterwards. A pending worldgen village guard is neither. The checks run in the order of
 * {@link RecruitRules#check}, here and in the snapshot alike.
 */
public final class Recruiting {
    private static final Logger LOGGER = LogUtils.getLogger();

    private Recruiting() {}

    /** The state of the checks for one player and guard at this moment. {@code from}: the guard's settlement (village guards only). */
    record Check(Reason reason, RecruitRules.Target target, int cost, int emeralds, double reputation, double needed,
                 int personal, int cap, Optional<Settlement> from, Optional<Guard> partner) {}

    /** Success or refusal, and the emeralds paid. */
    public record Outcome(GuardOrders.Result result, int paid) {
        public boolean success() {
            return result.success();
        }
    }

    /** A village guard: loaded, no owner, a member of a settlement that still exists (a pending guard is no member yet). */
    static Optional<Settlement> villageOf(GarrisonData data, Guard guard) {
        if (!GuardOrders.loaded(guard)) return Optional.empty();
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        if (duty.owner().isPresent() || duty.membership().pendingVillage()) return Optional.empty();
        return Memberships.settlementOf(data, duty);
    }

    /**
     * A stray: loaded, no owner, a member of no existing settlement, and not a worldgen village guard waiting for its
     * village (that one belongs to its village once found, so it is never recruitable as a stray).
     */
    static boolean strayOf(GarrisonData data, Guard guard) {
        if (!GuardOrders.loaded(guard)) return false;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        return !duty.membership().pendingVillage() && Authority.kindOf(data, duty) == GuardKind.STRAY;
    }

    static Check check(ServerPlayer player, Guard guard) {
        GarrisonData data = GarrisonData.get(player.level().getServer());
        boolean acting = Authority.isActing(player);
        Optional<Settlement> from = acting ? villageOf(data, guard) : Optional.empty();
        RecruitRules.Target target = targetOf(data, acting, guard);
        Optional<Guard> partner = Seats.pairOf(guard);
        boolean creative = player.isCreative();
        int owned = from.map(s -> data.ownedFrom(player.getUUID(), s.id())).orElse(0);
        int cost = priceOf(player, guard, target, owned, creative);
        if (partner.isPresent()) {
            // Two guards on one mount are recruited together: the second is the next one from its settlement, and the
            // mount's surcharge is paid once, below.
            RecruitRules.Target other = targetOf(data, acting, partner.get());
            if (other == RecruitRules.Target.NONE) target = RecruitRules.Target.NONE;
            else if (other == RecruitRules.Target.VILLAGE) target = RecruitRules.Target.VILLAGE;
            Optional<Settlement> otherFrom = acting ? villageOf(data, partner.get()) : Optional.empty();
            boolean same = from.isPresent() && otherFrom.isPresent() && from.get().id().equals(otherFrom.get().id());
            int otherOwned = otherFrom.map(s -> data.ownedFrom(player.getUUID(), s.id())).orElse(0) + (same ? 1 : 0);
            cost += priceOf(player, partner.get(), other, otherOwned, creative);
        }
        cost = RecruitRules.withMountSurcharge(cost, Seats.ridesLinkedMount(guard), GarrisonConfig.RECRUIT_MOUNTED_SURCHARGE.get());
        int emeralds = emeralds(player);
        double reputation = data.standing(player.getUUID()).reputation();
        // A stray needs no reputation: the card carries 0 so nothing reads as a reputation requirement.
        double needed = target == RecruitRules.Target.STRAY ? 0 : GarrisonConfig.RECRUIT_MIN_REPUTATION.get();
        int personal = Caps.personal(data, player.getUUID());
        int cap = SettlementCaps.personalCap();
        // The player must manage the settlement of every village guard recruited, so one rider never gets in through the other.
        boolean mayHere = (from.isEmpty() || Authority.mayUseGuardSlots(player, from.get().id()))
                && partner.map(p -> villageOf(data, p)).flatMap(o -> o).map(s -> Authority.mayUseGuardSlots(player, s.id())).orElse(true);
        Reason reason = RecruitRules.check(target, mayHere, reputation, needed, personal, cap, emeralds, cost, creative,
                partner.isPresent() ? 2 : 1);
        return new Check(reason, target, cost, emeralds, reputation, needed, personal, cap, from, partner);
    }

    private static RecruitRules.Target targetOf(GarrisonData data, boolean acting, Guard guard) {
        return acting && villageOf(data, guard).isPresent() ? RecruitRules.Target.VILLAGE
                : acting && strayOf(data, guard) ? RecruitRules.Target.STRAY : RecruitRules.Target.NONE;
    }

    /** What this guard alone costs, gear included, without any mount surcharge. */
    private static int priceOf(ServerPlayer player, Guard guard, RecruitRules.Target target, int owned, boolean creative) {
        int cost = creative ? 0 : RecruitRules.cost(target, owned, GarrisonConfig.RECRUIT_BASE_COST.get(),
                GarrisonConfig.RECRUIT_COST_STEP.get(), GarrisonConfig.STRAY_RECRUIT_COST.get());
        if (cost > 0) cost = RecruitRules.costWithGear(cost, RecruitGear.pieces(guard), GarrisonConfig.RECRUIT_GEAR_ARMOUR_PERCENT.get(),
                GarrisonConfig.RECRUIT_GEAR_WEAPON_PERCENT.get(), GarrisonConfig.RECRUIT_GEAR_OFFHAND_PERCENT.get());
        return cost;
    }

    /** What the viewer's Recruit card shows; {@link RecruitOffer#NONE} for anything but a village guard or a stray. */
    public static RecruitOffer offer(ServerPlayer viewer, Guard guard) {
        Check c = check(viewer, guard);
        if (c.reason() == Reason.NOT_RECRUITABLE) return RecruitOffer.NONE;
        int reputation = c.target() == RecruitRules.Target.STRAY ? 0 : (int) Math.floor(c.reputation());
        return new RecruitOffer(c.reason(), c.cost(), c.emeralds(), reputation, (int) Math.ceil(c.needed()), c.cap(), c.partner().isPresent(), c.personal());
    }

    /** True when the viewer sees a Recruit card for this guard (active or greyed out). */
    public static boolean offered(ServerPlayer viewer, Guard guard) {
        return offer(viewer, guard).shown();
    }

    /**
     * Recruits the guard for the player after checking everything again. On success the emeralds are taken (counted
     * first, then exactly the cost removed, in this tick) and, in one duty write, the player owns the guard, it leaves its
     * settlement with that settlement as its origin, and it stays where it stands (role STAY) with no territory, post,
     * route or leader. A recruited stray gets no origin (released later, it becomes a stray again); a stale membership
     * of a settlement that is gone is cleared. A refusal changes nothing.
     */
    public static Outcome recruit(ServerPlayer player, Guard guard) {
        Check c = check(player, guard);
        GuardOrders.Result refusal = switch (c.reason()) {
            case OK -> null;
            case NONE, NOT_RECRUITABLE -> GuardOrders.Result.refuse("recruit_not_recruitable");
            case NO_REPUTATION -> GuardOrders.Result.refuse("recruit_reputation", (int) Math.ceil(c.needed()));
            case NOT_MANAGER -> GuardOrders.Result.refuse("recruit_not_manager", c.from().map(s -> GarrisonData.get(player.level().getServer()).name(s.id())).orElse(""));
            case NO_SLOT -> c.partner().isPresent() ? GuardOrders.Result.refuse("recruit_slot_pair", c.personal(), c.cap())
                    : GuardOrders.Result.refuse("recruit_slot", c.personal(), c.cap());
            case NO_EMERALDS -> GuardOrders.Result.refuse("recruit_emeralds", c.cost(), c.emeralds());
        };
        if (refusal != null) return new Outcome(refusal, 0);
        Optional<UUID> origin = c.target() == RecruitRules.Target.VILLAGE ? c.from().map(Settlement::id) : Optional.empty();
        if (c.cost() > 0 && !take(player, c.cost())) {
            // Cannot happen after the count above in the same tick; refuse rather than give the guard away.
            return new Outcome(GuardOrders.Result.refuse("recruit_emeralds", c.cost(), emeralds(player)), 0);
        }
        Optional<UUID> originOther = Optional.empty();
        if (c.partner().isPresent()) {
            // Both riders are checked completely above; only the second one's settlement is read here.
            originOther = villageOf(GarrisonData.get(player.level().getServer()), c.partner().get()).map(Settlement::id);
            for (Guard rider : new Guard[] {guard, c.partner().get()}) {
                Optional<UUID> riderOrigin = rider == guard ? origin : originOther;
                makePersonal(player, rider, riderOrigin);
            }
            LOGGER.debug("Player {} recruited the pair {} and {} for {} emeralds", player.getUUID(), guard.getUUID(),
                    c.partner().get().getUUID(), c.cost());
            return new Outcome(GuardOrders.Result.OK, c.cost());
        }
        makePersonal(player, guard, origin);
        if (origin.isPresent()) {
            LOGGER.debug("Player {} recruited guard {} from settlement {} for {} emeralds", player.getUUID(), guard.getUUID(), origin.get(), c.cost());
        } else {
            LOGGER.debug("Player {} recruited stray guard {} for {} emeralds", player.getUUID(), guard.getUUID(), c.cost());
        }
        return new Outcome(GuardOrders.Result.OK, c.cost());
    }

    private static void makePersonal(ServerPlayer player, Guard guard, Optional<UUID> origin) {
        guard.setFollowing(false);
        guard.setPatrolling(false);
        DutyState.of(guard).orderGiven();
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        GlobalPos here = GlobalPos.of(guard.level().dimension(),
                Homes.groundSpot(guard).orElseGet(() -> guard.blockPosition().immutable()));
        GuardDuty next = before.withCommander(Optional.of(player.getUUID())).withLeader(Optional.empty())
                .withRole(GuardRole.STAY).withHome(Optional.of(here))
                .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty())
                .withMembership(before.membership().left().withOrigin(origin));
        GuardDuties.set(guard, next);
    }

    /** Emeralds in the player's inventory (every slot, offhand and armour included). */
    public static int emeralds(Player player) {
        Inventory inventory = player.getInventory();
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(Items.EMERALD)) count += stack.getCount();
        }
        return count;
    }

    /** Removes exactly {@code amount} emeralds, or nothing when there are fewer. */
    static boolean take(Player player, int amount) {
        if (emeralds(player) < amount) return false;
        Inventory inventory = player.getInventory();
        int left = amount;
        for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.is(Items.EMERALD)) continue;
            int n = Math.min(left, stack.getCount());
            stack.shrink(n);
            left -= n;
        }
        inventory.setChanged();
        return true;
    }
}
