package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.settlement.GuardScan;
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
        // A guard that target leads for this sender loses its leader at once; unloaded ones are caught by the duty check.
        for (ServerLevel level : sender.level().getServer().getAllLevels()) {
            for (Guard guard : followersToCheck(sender, target, level, data)) {
                GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
                if (guard.isFollowing() && duty.commander().equals(Optional.of(sender.getUUID()))
                        && duty.leader().equals(Optional.of(target))) {
                    GuardOrders.endUntrustedFollow(guard);
                }
            }
        }
        return GuardOrders.Result.OK;
    }

    /**
     * Loaded guards that could follow {@code target} for the sender, found by box instead of a full-level scan. A
     * follower stays within the leash of its leader, so the boxes are the ones around the target (if online here), the
     * sender, and the settlements where the sender owns a territory, each wide enough for a guard that is away from its
     * post. A follower outside all of them is ended by the duty check on its next tick (DutyState.repair).
     */
    private static Collection<Guard> followersToCheck(ServerPlayer sender, UUID target, ServerLevel level, GarrisonData data) {
        Map<Integer, Guard> found = new LinkedHashMap<>();
        int reach = GuardScan.reach();
        ServerPlayer leader = level.getServer().getPlayerList().getPlayer(target);
        if (leader != null && leader.level() == level) {
            GuardScan.around(level, leader.blockPosition(), reach).forEach(g -> found.putIfAbsent(g.getId(), g));
        }
        if (sender.level() == level) {
            GuardScan.around(level, sender.blockPosition(), reach).forEach(g -> found.putIfAbsent(g.getId(), g));
        }
        for (Settlement s : data.settlements()) {
            if (!s.dimension().equals(level.dimension())) continue;
            if (data.territoriesOf(s.id()).stream().noneMatch(t -> t.ownerId().equals(sender.getUUID()))) continue;
            GuardScan.inWithReturnRange(level, s).forEach(g -> found.putIfAbsent(g.getId(), g));
        }
        return found.values();
    }

    private static GuardOrders.Result refuse(String key) {
        return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.trust." + key));
    }
}
