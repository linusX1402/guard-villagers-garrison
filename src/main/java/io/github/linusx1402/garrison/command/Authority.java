package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CommandKind;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The only place that turns live game state into a {@link CommandPolicy} decision. Rank and trust come from
 * {@link GarrisonData}; the base mod's owner is never read, and operators get no bypass.
 */
public final class Authority {
    private Authority() {}

    /** The stored commander, else the leader while the guard follows and that player is online. */
    public static Optional<UUID> effectiveCommander(Guard guard) {
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        if (duty.commander().isPresent()) return duty.commander();
        MinecraftServer server = guard.level().getServer();
        if (server != null && guard.isFollowing() && duty.leader().isPresent()
                && server.getPlayerList().getPlayer(duty.leader().get()) != null) {
            return duty.leader();
        }
        return Optional.empty();
    }

    public static boolean hasRank(MinecraftServer server, UUID player) {
        return GarrisonData.get(server).standing(player).commander();
    }

    public static boolean mayCommand(ServerPlayer player, Guard guard, CommandKind kind) {
        if (!isActing(player)) return false;
        MinecraftServer server = player.level().getServer();
        GarrisonData data = GarrisonData.get(server);
        Optional<UUID> commander = effectiveCommander(guard);
        boolean trusted = commander.isPresent() && data.standing(commander.get()).trusts(player.getUUID());
        return CommandPolicy.mayCommand(kind, player.getUUID(), data.standing(player.getUUID()).commander(),
                commander, trusted);
    }

    public static boolean mayEditTerritory(ServerPlayer player, Territory territory) {
        if (!isActing(player)) return false;
        GarrisonData data = GarrisonData.get(player.level().getServer());
        boolean trusted = data.standing(territory.ownerId()).trusts(player.getUUID());
        return CommandPolicy.mayEditTerritory(player.getUUID(), data.standing(player.getUUID()).commander(),
                territory.ownerId(), trusted);
    }

    /** Creating a territory and editing one's own trust list: a live player with the rank. */
    public static boolean mayCreateTerritory(ServerPlayer player) {
        return isActing(player) && hasRank(player.level().getServer(), player.getUUID());
    }

    public static boolean isActing(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isRemoved();
    }
}
