package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CommandKind;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import io.github.linusx1402.garrison.rules.SettlementRule;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The only place that turns live game state into a {@link CommandPolicy} decision. Rank and trust come from
 * {@link GarrisonData}; authority comes from the guard's kind and its stored owner only (a leader gives none). The base
 * mod's owner is never read, and operators get no bypass.
 */
public final class Authority {
    private Authority() {}

    /** The guard's kind on the server: a membership of a settlement that no longer exists counts as none. */
    public static GuardKind kindOf(GarrisonData data, GuardDuty duty) {
        return GuardKind.of(duty.owner().isPresent(), Memberships.isMember(data, duty));
    }

    public static GuardKind kindOf(Guard guard) {
        MinecraftServer server = guard.level().getServer();
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        return server == null ? GuardKind.of(duty) : kindOf(GarrisonData.get(server), duty);
    }

    public static boolean hasRank(MinecraftServer server, UUID player) {
        return GarrisonData.get(server).standing(player).commander();
    }

    /** One bit per {@link Order} the player may give this guard now; 0 for a player who is not acting. */
    public static int allowed(ServerPlayer player, Guard guard) {
        if (!isActing(player)) return 0;
        GarrisonData data = GarrisonData.get(player.level().getServer());
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        Optional<UUID> owner = duty.owner();
        boolean trusted = owner.isPresent() && data.standing(owner.get()).trusts(player.getUUID());
        return CommandPolicy.allowed(kindOf(data, duty), player.getUUID(), data.standing(player.getUUID()).commander(),
                owner, trusted);
    }

    /** Like {@link #allowed(ServerPlayer, Guard)} for a guard that is not loaded, from its roster entry. */
    public static int allowed(ServerPlayer player, RosterEntry entry) {
        if (!isActing(player)) return 0;
        GarrisonData data = GarrisonData.get(player.level().getServer());
        boolean trusted = entry.owner().isPresent() && data.standing(entry.owner().get()).trusts(player.getUUID());
        GuardKind kind = GuardKind.of(entry.owner().isPresent(), entry.settlement().flatMap(data::settlement).isPresent());
        return CommandPolicy.allowed(kind, player.getUUID(), data.standing(player.getUUID()).commander(), entry.owner(), trusted);
    }

    public static boolean mayOrder(ServerPlayer player, Guard guard, Order order) {
        return order.in(allowed(player, guard));
    }

    /** True when the player may give at least one order of this kind (the card groups and old callers). */
    public static boolean mayCommand(ServerPlayer player, Guard guard, CommandKind kind) {
        return (allowed(player, guard) & (kind == CommandKind.SIMPLE ? CommandPolicy.SIMPLE_ORDERS : CommandPolicy.FULL_ORDERS)) != 0;
    }

    /** The one settlement rule for a live player: owner or whitelisted in an owned settlement, the rank in an unowned one. */
    public static boolean manages(ServerPlayer player, UUID settlementId) {
        if (!isActing(player)) return false;
        GarrisonData data = GarrisonData.get(player.level().getServer());
        return SettlementRule.manages(data.access(settlementId), player.getUUID(), data.standing(player.getUUID()).commander());
    }

    /** Editing a territory (shapes, name, delete) follows {@link #manages}. */
    public static boolean mayEditTerritory(ServerPlayer player, Territory territory) {
        return manages(player, territory.settlementId());
    }

    /** Editing one's own trust list: a live player with the rank. */
    public static boolean mayCreateTerritory(ServerPlayer player) {
        return isActing(player) && hasRank(player.level().getServer(), player.getUUID());
    }

    public static boolean isActing(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isRemoved();
    }
}
