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

        Resolved who = resolve(server, data, name);
        if (who.refusal() != null) return refuse(who.refusal());
        UUID target = who.player();
        String display = who.display();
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

    /**
     * Names of players online whom {@code viewer} may add to their personal trust list now: nobody without the commander rank,
     * never the viewer or an already trusted player. Sorted, capped like the list.
     */
    public static List<String> addable(ServerPlayer viewer) {
        if (!Authority.mayCreateTerritory(viewer)) return List.of();
        MinecraftServer server = viewer.level().getServer();
        var own = GarrisonData.get(server).standing(viewer.getUUID());
        return server.getPlayerList().getPlayers().stream()
                .filter(p -> !p.getUUID().equals(viewer.getUUID()) && !own.trusts(p.getUUID()))
                .map(p -> p.getGameProfile().name()).map(n -> n.length() <= NetLimits.TEXT ? n : n.substring(0, NetLimits.TEXT))
                .sorted(String.CASE_INSENSITIVE_ORDER).limit(NetLimits.TRUSTED_PLAYERS).toList();
    }

    /** A resolved player, or the refusal key ({@code unknown_player}, {@code ambiguous}). */
    public record Resolved(@org.jetbrains.annotations.Nullable UUID player, String display, @org.jetbrains.annotations.Nullable String refusal) {}

    /**
     * Online players by name first, then players this world has seen under that name; never a profile lookup. Two known
     * accounts under one name are refused rather than guessed.
     */
    public static Resolved resolve(MinecraftServer server, GarrisonData data, String name) {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return new Resolved(online.getUUID(), online.getGameProfile().name(), null);
        List<UUID> known = data.knownPlayersByName(name);
        if (known.isEmpty()) return new Resolved(null, "", "unknown_player");
        if (known.size() > 1) return new Resolved(null, "", "ambiguous");
        return new Resolved(known.get(0), data.standing(known.get(0)).lastKnownName(), null);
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
