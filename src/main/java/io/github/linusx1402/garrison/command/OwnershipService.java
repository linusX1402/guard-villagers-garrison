package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementAccess;
import io.github.linusx1402.garrison.network.OrdersSync;
import io.github.linusx1402.garrison.rules.ClaimState;
import io.github.linusx1402.garrison.rules.SettlementRule;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Claim, transfer and the whitelist and blacklist of a settlement. The caller has checked the board (reach, level, its
 * settlement); everything else (who the sender is, rank, limit, price, who may edit) is checked here, per call. A refusal
 * changes nothing. {@link SettlementAccess} keeps the list invariants; this class turns its silent no-ops into refusals.
 */
public final class OwnershipService {
    private static final String KEY = "message.guardvillagersgarrison.ownership.";

    private OwnershipService() {}

    /** Emeralds a claim costs this player now: nothing for creative players. */
    public static int price(ServerPlayer player) {
        return player.isCreative() ? 0 : GarrisonConfig.CLAIM_PRICE.get();
    }

    /** Whether the player may claim the settlement now, from the saved data and their inventory. */
    public static ClaimState claimState(ServerPlayer player, UUID settlement) {
        GarrisonData data = GarrisonData.get(player.level().getServer());
        UUID id = player.getUUID();
        SettlementAccess access = data.access(settlement);
        boolean whitelistOnly = access.owner().isEmpty() && !access.whitelist().isEmpty() && !access.whitelist().contains(id);
        return ClaimState.of(access.owner().isPresent(), whitelistOnly, data.standing(id).commander(), data.ownedCount(id),
                GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get(), Recruiting.emeralds(player), price(player), player.isCreative());
    }

    /**
     * Claims an unowned settlement: owner, rank, limit and emeralds are checked, then the emeralds are taken and the owner
     * is set in the same step on the server thread. A second claim finds an owner and pays nothing.
     */
    public static GuardOrders.Result claim(ServerPlayer player, Settlement settlement) {
        if (!Authority.isActing(player)) return refuse("denied");
        switch (claimState(player, settlement.id())) {
            case OWNED -> { return refuse("claim_owned"); }
            case WHITELIST_ONLY -> { return refuse("claim_whitelist_only"); }
            case NO_RANK -> { return refuse("claim_no_rank"); }
            case LIMIT -> { return new GuardOrders.Result(Component.translatable(KEY + "claim_limit", GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get())); }
            case NO_EMERALDS -> { return new GuardOrders.Result(Component.translatable(KEY + "claim_emeralds", price(player))); }
            case OK -> { }
        }
        int price = price(player);
        if (price > 0 && !Recruiting.take(player, price)) return new GuardOrders.Result(Component.translatable(KEY + "claim_emeralds", price));
        GarrisonData data = GarrisonData.get(player.level().getServer());
        data.setAccess(settlement.id(), data.access(settlement.id()).withOwner(Optional.of(player.getUUID())));
        return GuardOrders.Result.OK;
    }

    /**
     * Owner only: leaves the settlement. Only the owner goes: guards, land, level, name, territories and the player's personal guards stay.
     * With an empty whitelist it is then open to anyone with the rank (the blacklist is cleared); otherwise only the whitelisted
     * players manage and claim it. Nothing is paid back.
     */
    public static GuardOrders.Result abandon(ServerPlayer player, Settlement settlement) {
        if (!Authority.isActing(player)) return refuse("denied");
        GarrisonData data = GarrisonData.get(player.level().getServer());
        SettlementAccess access = data.access(settlement.id());
        GuardOrders.Result denied = ownerCheck(access, player);
        if (denied != null) return denied;
        data.setAccess(settlement.id(), access.withOwner(Optional.empty()));
        return GuardOrders.Result.OK;
    }

    /**
     * Owner only: hands the settlement to a whitelisted player who has the commander rank (online or not) and owns fewer
     * settlements than the limit. The new owner leaves the whitelist, the old owner joins it. Immediate.
     */
    public static GuardOrders.Result transfer(ServerPlayer player, Settlement settlement, UUID target) {
        if (!Authority.isActing(player)) return refuse("denied");
        GarrisonData data = GarrisonData.get(player.level().getServer());
        SettlementAccess access = data.access(settlement.id());
        GuardOrders.Result denied = ownerCheck(access, player);
        if (denied != null) return denied;
        if (!access.whitelist().contains(target)) return refuse("transfer_not_whitelisted");
        if (!data.standing(target).commander()) return refuse("transfer_no_rank");
        if (data.ownedCount(target) >= GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get()) return refuse("transfer_limit");
        data.setAccess(settlement.id(), access.withOwner(Optional.of(target)).withWhitelisted(player.getUUID()));
        return GuardOrders.Result.OK;
    }

    /**
     * Owner only: puts the named player (online, or known to this world, resolved like a trust entry) on the whitelist or
     * the blacklist and off the other list. Blacklisting closes that player's open desk at once.
     */
    public static GuardOrders.Result addToList(ServerPlayer player, Settlement settlement, String rawName, boolean blacklist) {
        if (!Authority.isActing(player)) return refuse("denied");
        MinecraftServer server = player.level().getServer();
        GarrisonData data = GarrisonData.get(server);
        SettlementAccess access = data.access(settlement.id());
        GuardOrders.Result denied = ownerCheck(access, player);
        if (denied != null) return denied;
        String name = TerritoryService.cleanName(rawName);
        if (name == null) return refuse("bad_name");
        TrustService.Resolved who = TrustService.resolve(server, data, name);
        if (who.refusal() != null) return refuse(who.refusal());
        UUID target = who.player();
        if (access.owner().filter(target::equals).isPresent()) return refuse("self");
        if ((blacklist ? access.blacklist() : access.whitelist()).contains(target)) return refuse("already");
        if (access.full(blacklist)) return refuse("full");
        SettlementAccess next = blacklist ? access.withBlacklisted(target) : access.withWhitelisted(target);
        if (next.equals(access)) return refuse("full");
        data.setAccess(settlement.id(), next);
        // Keeps a name to show for a player who has no standing of their own yet; nothing else of theirs is touched.
        if (data.standing(target).lastKnownName().isEmpty() && !who.display().isEmpty()) {
            data.updateStanding(target, s -> s.withLastKnownName(who.display()));
        }
        if (blacklist) {
            OrdersSync.closeBoardFor(server, settlement.id(), target, Component.translatable(KEY + "blacklisted_closed"));
        }
        return GuardOrders.Result.OK;
    }

    /** Owner only: takes the player off the whitelist or the blacklist they are on. */
    public static GuardOrders.Result removeFromList(ServerPlayer player, Settlement settlement, UUID target, boolean blacklist) {
        if (!Authority.isActing(player)) return refuse("denied");
        GarrisonData data = GarrisonData.get(player.level().getServer());
        SettlementAccess access = data.access(settlement.id());
        GuardOrders.Result denied = ownerCheck(access, player);
        if (denied != null) return denied;
        if (!(blacklist ? access.blacklist() : access.whitelist()).contains(target)) return refuse("not_listed");
        data.setAccess(settlement.id(), access.without(target));
        return GuardOrders.Result.OK;
    }

    /** Null for the owner; else the refusal ({@code not_owned} for an unowned settlement, which has no lists). */
    private static GuardOrders.Result ownerCheck(SettlementAccess access, ServerPlayer player) {
        if (access.owner().isEmpty()) return refuse("not_owned");
        return SettlementRule.ownerOnly(access, player.getUUID()) ? null : refuse("only_owner");
    }

    private static GuardOrders.Result refuse(String key) {
        return new GuardOrders.Result(Component.translatable(KEY + key));
    }
}
