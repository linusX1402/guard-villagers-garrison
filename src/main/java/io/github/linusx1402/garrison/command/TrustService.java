package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import tallestegg.guardvillagers.common.entities.Guard;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;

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
            List<UUID> known = data.knownPlayersByName(name);
            if (known.isEmpty()) return refuse("unknown_player");
            // Two accounts that were seen under this name: guessing could trust the wrong one.
            if (known.size() > 1) return refuse("ambiguous");
            target = known.get(0);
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
        // A loaded guard of the sender that target leads loses its leader at once, found through the saved roster in every
        // level (no box scan). Unloaded ones are caught by the duty check when they load (DutyState.endRevokedFollow).
        MinecraftServer server = sender.level().getServer();
        for (RosterEntry entry : List.copyOf(data.ownedGuards(sender.getUUID()))) {
            Guard guard = RosterLookup.loaded(server, entry).orElse(null);
            if (guard == null) continue;
            GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
            if (guard.isFollowing() && duty.commander().equals(Optional.of(sender.getUUID()))
                    && duty.leader().equals(Optional.of(target))) {
                GuardOrders.endUntrustedFollow(guard);
            }
        }
        return GuardOrders.Result.OK;
    }

    private static GuardOrders.Result refuse(String key) {
        return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.trust." + key));
    }
}
