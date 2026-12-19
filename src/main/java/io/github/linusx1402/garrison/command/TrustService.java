package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * The sender's own trust list. Only the sender's list can change; names are resolved from online players and
 * from players the mod already knows, never through a profile lookup.
 */
public final class TrustService {
    private TrustService() {}

    public static GuardOrders.Result add(ServerPlayer sender, String rawName) {
        if (!Authority.mayCreateTerritory(sender)) return refuse("no_rank");
        String name = TerritoryService.cleanName(rawName);
        if (name == null) return refuse("bad_name");
        MinecraftServer server = sender.level().getServer();
        GarrisonData data = GarrisonData.get(server);

        UUID target;
        String display;
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) {
            target = online.getUUID();
            display = online.getGameProfile().name();
        } else {
            Optional<UUID> known = data.knownPlayerByName(name);
            if (known.isEmpty()) return refuse("unknown_player");
            target = known.get();
            display = data.standing(target).lastKnownName();
        }
        if (target.equals(sender.getUUID())) return refuse("self");
        var own = data.standing(sender.getUUID());
        if (own.trusts(target)) return refuse("already");
        if (own.trusted().size() >= NetLimits.TRUSTED_PLAYERS) return refuse("full");

        data.updateStanding(sender.getUUID(), s -> s.withTrusted(target, true));
        // Keeps a name to show for a player who has no standing of their own yet; their trust list is not touched.
        if (data.standing(target).lastKnownName().isEmpty()) {
            data.updateStanding(target, s -> s.withLastKnownName(display));
        }
        return GuardOrders.Result.OK;
    }

    public static GuardOrders.Result remove(ServerPlayer sender, UUID target) {
        if (!Authority.mayCreateTerritory(sender)) return refuse("no_rank");
        GarrisonData data = GarrisonData.get(sender.level().getServer());
        if (!data.standing(sender.getUUID()).trusts(target)) return refuse("not_trusted");
        data.updateStanding(sender.getUUID(), s -> s.withTrusted(target, false));
        return GuardOrders.Result.OK;
    }

    private static GuardOrders.Result refuse(String key) {
        return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.trust." + key));
    }
}
