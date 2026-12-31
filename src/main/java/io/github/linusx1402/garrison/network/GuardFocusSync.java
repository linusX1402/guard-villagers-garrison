package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.Homes;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The guard each player has selected with the orders scroll. {@link OrdersSync} refreshes it twice a second and after
 * orders: a view goes out when it changed, an empty one when the guard died, was released or may no longer be ordered, or
 * when the player holds no scroll any more. Every refresh checks the authority again. Runtime only, never saved.
 */
public final class GuardFocusSync {
    private static final Map<UUID, GuardFocus> FOCUS = new HashMap<>();
    /** The numbers last sent to each player, see {@link GuardNumbersPayload}; no entry means none. */
    private static final Map<UUID, Map<Integer, Integer>> NUMBERS = new HashMap<>();

    private GuardFocusSync() {}

    /** Selects a guard, or deselects. A refusal also ends an older selection, and the client is told so. */
    static GuardOrders.Result select(ServerPlayer player, Optional<UUID> guard) {
        if (guard.isEmpty()) {
            clear(player);
            return GuardOrders.Result.OK;
        }
        Optional<GuardFocus> view = view(player, guard.get());
        if (view.isEmpty()) {
            FOCUS.remove(player.getUUID());
            GarrisonNetwork.send(player, GuardFocusViewPayload.EMPTY);
            // One answer for unknown, foreign and stray guards, so nobody can probe for them.
            return new GuardOrders.Result(ServerHandlers.reason(TerritoryService.holdsOrders(player) ? "no_orders" : "no_scroll"));
        }
        FOCUS.put(player.getUUID(), view.get());
        GarrisonNetwork.send(player, new GuardFocusViewPayload(view));
        return GuardOrders.Result.OK;
    }

    static void refresh(ServerPlayer player) {
        GuardFocus before = FOCUS.get(player.getUUID());
        if (before == null) return;
        Optional<GuardFocus> now = view(player, before.guard());
        if (now.isEmpty()) {
            clear(player);
        } else if (!now.get().equals(before)) {
            FOCUS.put(player.getUUID(), now.get());
            GarrisonNetwork.send(player, new GuardFocusViewPayload(now));
        }
    }

    static void clear(ServerPlayer player) {
        if (FOCUS.remove(player.getUUID()) != null) GarrisonNetwork.send(player, GuardFocusViewPayload.EMPTY);
    }

    static void forget(UUID player) {
        FOCUS.remove(player);
        NUMBERS.remove(player);
    }

    /** Tells a scroll holder the numbers of the guards around them, so the scroll names the aimed one like the screens do. */
    static void refreshNumbers(ServerPlayer player) {
        Map<Integer, Integer> now = new HashMap<>();
        if (TerritoryService.holdsOrders(player)) {
            GarrisonData data = GarrisonData.get(player.level().getServer());
            for (Guard guard : player.level().getEntitiesOfClass(Guard.class, player.getBoundingBox().inflate(NetLimits.GUARD_REACH))) {
                int number = data.guardNumber(guard.getUUID());
                if (number > 0 && now.size() < NetLimits.LISTED_GUARDS && Authority.allowed(player, guard) != 0) now.put(guard.getId(), number);
            }
        }
        if (now.equals(NUMBERS.getOrDefault(player.getUUID(), Map.of()))) return;
        if (now.isEmpty()) NUMBERS.remove(player.getUUID()); else NUMBERS.put(player.getUUID(), now);
        GarrisonNetwork.send(player, new GuardNumbersPayload(now));
    }

    /** Empty when the player holds no scroll, or may give this guard no order (strays are on no roster and take none). */
    private static Optional<GuardFocus> view(ServerPlayer player, UUID id) {
        if (!Authority.isActing(player) || !TerritoryService.holdsOrders(player)) return Optional.empty();
        MinecraftServer server = player.level().getServer();
        GarrisonData data = GarrisonData.get(server);
        Optional<RosterEntry> saved = data.rosterEntry(id);
        if (saved.isEmpty()) return Optional.empty();
        Optional<Guard> live = RosterLookup.loaded(server, saved.get());
        int orders = live.map(g -> Authority.allowed(player, g)).orElseGet(() -> Authority.allowed(player, saved.get()));
        if (orders == 0) return Optional.empty();
        RosterEntry e = live.map(g -> Rosters.entryOf(g, 0)).orElse(saved.get());
        int entityId = live.filter(g -> g.level() == player.level()).map(Guard::getId).orElse(-1);
        return Optional.of(new GuardFocus(id, entityId, e.name(), orders, e.role(), e.territory(),
                GuardAssignment.of(e.post(), e.route(), data.guardNumber(id), e.home(), PlaceNames.of(data, PlaceNames.campFor(data::camp, e.owner(), player.getUUID()), e), e.role(), Homes.centre(data, e.settlement())), GarrisonConfig.HOME_RADIUS.get(), e.lastPos()));
    }
}
