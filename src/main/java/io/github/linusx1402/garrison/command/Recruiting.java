package io.github.linusx1402.garrison.command;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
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
 * guard leaves its settlement (which gets no replacement) and remembers it as its origin. The checks run in the order of
 * {@link RecruitRules#check}, here and in the snapshot alike.
 */
public final class Recruiting {
    private static final Logger LOGGER = LogUtils.getLogger();

    private Recruiting() {}

    /** The state of the checks for one player and guard at this moment. {@code from}: the guard's settlement (village guards only). */
    record Check(Reason reason, int cost, int emeralds, double reputation, double needed, int personal, int cap,
                 Optional<Settlement> from) {}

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

    static Check check(ServerPlayer player, Guard guard) {
        GarrisonData data = GarrisonData.get(player.level().getServer());
        Optional<Settlement> from = Authority.isActing(player) ? villageOf(data, guard) : Optional.empty();
        boolean creative = player.isCreative();
        int owned = from.map(s -> data.ownedFrom(player.getUUID(), s.id())).orElse(0);
        int cost = creative ? 0 : RecruitRules.cost(owned, GarrisonConfig.RECRUIT_BASE_COST.get(), GarrisonConfig.RECRUIT_COST_STEP.get());
        int emeralds = emeralds(player);
        double reputation = data.standing(player.getUUID()).reputation();
        double needed = GarrisonConfig.RECRUIT_MIN_REPUTATION.get();
        int personal = Caps.personal(data, player.getUUID());
        int cap = SettlementCaps.personalCap();
        Reason reason = RecruitRules.check(from.isPresent(), reputation, needed, personal, cap, emeralds, cost, creative);
        return new Check(reason, cost, emeralds, reputation, needed, personal, cap, from);
    }

    /** What the viewer's Recruit card shows; {@link RecruitOffer#NONE} for anything but a village guard. */
    public static RecruitOffer offer(ServerPlayer viewer, Guard guard) {
        Check c = check(viewer, guard);
        if (c.reason() == Reason.NOT_RECRUITABLE) return RecruitOffer.NONE;
        return new RecruitOffer(c.reason(), c.cost(), c.emeralds(), (int) Math.floor(c.reputation()), (int) Math.ceil(c.needed()), c.cap());
    }

    /** True when the viewer sees a Recruit card for this guard (active or greyed out). */
    public static boolean offered(ServerPlayer viewer, Guard guard) {
        return offer(viewer, guard).shown();
    }

    /**
     * Recruits the guard for the player after checking everything again. On success the emeralds are taken (counted
     * first, then exactly the cost removed, in this tick) and, in one duty write, the player owns the guard, it leaves its
     * settlement with that settlement as its origin, and it stays where it stands (role STAY) with no territory, post,
     * route or leader. A refusal changes nothing.
     */
    public static Outcome recruit(ServerPlayer player, Guard guard) {
        Check c = check(player, guard);
        GuardOrders.Result refusal = switch (c.reason()) {
            case OK -> null;
            case NONE, NOT_RECRUITABLE -> GuardOrders.Result.refuse("recruit_not_village");
            case NO_REPUTATION -> GuardOrders.Result.refuse("recruit_reputation", (int) Math.ceil(c.needed()));
            case NO_SLOT -> GuardOrders.Result.refuse("recruit_slot", c.personal(), c.cap());
            case NO_EMERALDS -> GuardOrders.Result.refuse("recruit_emeralds", c.cost(), c.emeralds());
        };
        if (refusal != null) return new Outcome(refusal, 0);
        Settlement from = c.from().orElseThrow();
        if (c.cost() > 0 && !take(player, c.cost())) {
            // Cannot happen after the count above in the same tick; refuse rather than give the guard away.
            return new Outcome(GuardOrders.Result.refuse("recruit_emeralds", c.cost(), emeralds(player)), 0);
        }
        guard.setFollowing(false);
        guard.setPatrolling(false);
        DutyState.of(guard).orderGiven();
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        GlobalPos here = GlobalPos.of(guard.level().dimension(), guard.blockPosition().immutable());
        GuardDuty next = before.withCommander(Optional.of(player.getUUID())).withLeader(Optional.empty())
                .withRole(GuardRole.STAY).withHome(Optional.of(here))
                .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty())
                .withMembership(before.membership().left().withOrigin(Optional.of(from.id())));
        GuardDuties.set(guard, next);
        LOGGER.debug("Player {} recruited guard {} from settlement {} for {} emeralds", player.getUUID(), guard.getUUID(), from.id(), c.cost());
        return new Outcome(GuardOrders.Result.OK, c.cost());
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
