package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PendingUnassign;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import io.github.linusx1402.garrison.ai.Rosters;
import tallestegg.guardvillagers.common.entities.Guard;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * Unassigns a guard that is not loaded: the roster entry goes back to HOME at once (its post or route is free for others),
 * and a {@link PendingUnassign} makes the guard follow when it loads. It needs the same authority as
 * {@link GuardOrders#unassign} on a loaded guard: ASSIGN for a territory duty, CAMP for a camp duty.
 */
public final class OfflineUnassign {
    private OfflineUnassign() {}

    /** The caller has already checked that the entry is the sender's to name (own guard, or a member of the board's settlement). */
    public static GuardOrders.Result apply(ServerPlayer player, UUID guardId) {
        var server = player.level().getServer();
        GarrisonData data = GarrisonData.get(server);
        Optional<RosterEntry> found = data.rosterEntry(guardId);
        if (found.isEmpty()) return new GuardOrders.Result(net.minecraft.network.chat.Component.translatable("message.guardvillagersgarrison.net.unknown_guard"));
        RosterEntry entry = found.get();
        Optional<Guard> loaded = RosterLookup.loaded(server, entry);
        if (loaded.isPresent() && GuardOrders.loaded(loaded.get())) return GuardOrders.unassign(player, loaded.get());

        GuardRole role = entry.role();
        boolean territory = role == GuardRole.AREA || role == GuardRole.POST || role == GuardRole.PATROL;
        int allowed = Authority.allowed(player, entry);
        // A player who may give this guard no order at all does not learn what it does.
        if (!(territory || role.isCamp() || allowed == 0)) return GuardOrders.Result.refuse("no_duty");
        if (!(role.isCamp() ? Order.CAMP : Order.ASSIGN).in(allowed)) {
            if (!Authority.isActing(player)) return GuardOrders.Result.refuse("denied");
            GuardKind kind = GuardKind.of(entry.owner().isPresent(), entry.settlement().flatMap(data::settlement).isPresent());
            if (kind == GuardKind.STRAY) return GuardOrders.Result.refuse("stray");
            return GuardOrders.Result.refuse("denied");
        }
        long now = Rosters.now(server);
        data.putRoster(entry.withoutDuty());
        data.putPendingUnassign(new PendingUnassign(guardId, now));
        return GuardOrders.Result.OK;
    }
}
