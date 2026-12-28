package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.menu.GuardMenu;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Keeps each orders scroll holder's {@link OrdersTerritoryPayload} current: territories for ranked holders, the own camp
 * for every holder. A payload goes out only when it differs from the last one sent, so polling is cheap; changes to
 * territories also call {@link #refreshAll}, camp actions sync their sender.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class OrdersSync {
    /** Checking twice a second finds equip and hotbar changes, which have no server event of their own. */
    private static final int CHECK_INTERVAL = 10;
    private static final Map<UUID, OrdersTerritoryPayload> LAST = new HashMap<>();

    private OrdersSync() {}

    public static void sync(ServerPlayer player) {
        GuardFocusSync.refresh(player);
        GuardFocusSync.refreshNumbers(player);
        // A camp selection without a camp (broken, or never there) acts as "nothing selected" and is dropped here.
        io.github.linusx1402.garrison.command.CampService.clearStaleSelection(player);
        OrdersTerritoryPayload now = SnapshotFactory.orders(player);
        OrdersTerritoryPayload before = LAST.getOrDefault(player.getUUID(), OrdersTerritoryPayload.EMPTY);
        if (now.equals(before)) return;
        if (now.isEmpty()) LAST.remove(player.getUUID()); else LAST.put(player.getUUID(), now);
        GarrisonNetwork.send(player, now);
    }

    public static void refreshAll(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) sync(player);
    }

    // ---- open views ------------------------------------------------------------------------------------------

    /** The board screen asks again every 5 seconds; a viewer that stayed silent for this long has closed it. */
    static final long BOARD_LEASE_TICKS = 250;
    /** The guard orders screen never asks again, so the lease is longer; a stale push to a closed screen is ignored. */
    static final long GUARD_LEASE_TICKS = 1200;

    private record BoardView(BlockPos pos, UUID settlement, long seen) {}

    private record GuardView(int guard, long seen) {}

    private static final Map<UUID, BoardView> BOARDS = new HashMap<>();
    private static final Map<UUID, GuardView> GUARDS = new HashMap<>();

    /** Called whenever a board view goes to {@code player}: they have that settlement's board open. */
    static void trackBoard(ServerPlayer player, BlockPos boardPos, UUID settlement) {
        BOARDS.put(player.getUUID(), new BoardView(boardPos.immutable(), settlement, player.level().getGameTime()));
    }

    /** Called whenever a guard orders view goes to {@code player}. */
    static void trackGuard(ServerPlayer player, Guard guard) {
        GUARDS.put(player.getUUID(), new GuardView(guard.getId(), player.level().getGameTime()));
    }

    /**
     * Pushes a fresh view to everyone who has {@code settlement}'s board open, and to everyone with the orders view of
     * {@code guardId} open, except {@code sender} (who gets the answer to their own action). Nobody else is sent anything.
     * Every viewer is checked again: online, same level as the board, within board reach, still allowed to command.
     */
    public static void pushViews(MinecraftServer server, @Nullable UUID settlement, int guardId, @Nullable ServerPlayer sender) {
        if (settlement != null) {
            for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
                if (viewer == sender) continue;
                BoardView view = BOARDS.get(viewer.getUUID());
                if (view == null || !view.settlement().equals(settlement)) continue;
                if (viewer.level().getGameTime() - view.seen() > BOARD_LEASE_TICKS) {
                    BOARDS.remove(viewer.getUUID());
                    continue;
                }
                BoardAccess access = BoardAccess.resolve(viewer, view.pos(), false);
                if (access.refusal() != null || !access.settlement().id().equals(settlement)) continue;
                GarrisonNetwork.send(viewer, new BoardViewPayload(view.pos(), SnapshotFactory.board(viewer, access.level(), access.settlement(), view.pos()), false));
            }
        }
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer == sender) continue;
            Guard guard = viewedGuard(viewer);
            if (guard == null) continue;
            boolean affected = guard.getId() == guardId
                    || settlement != null && io.github.linusx1402.garrison.settlement.Memberships.actingSettlement(GarrisonData.get(server), guard)
                            .filter(s -> s.id().equals(settlement)).isPresent();
            if (!affected || !mayReceive(viewer, guard)) continue;
            GarrisonNetwork.send(viewer, new GuardOrdersViewPayload(SnapshotFactory.orders(viewer, guard)));
        }
    }

    /**
     * The guard whose screen {@code viewer} has open: the guard of their open {@link GuardMenu} (no lease, it lasts as long
     * as the screen), else the guard of a fresh orders view lease. Null when there is none or the guard is gone.
     */
    private static @Nullable Guard viewedGuard(ServerPlayer viewer) {
        if (viewer.containerMenu instanceof GuardMenu menu && menu.guard() != null && menu.guard().isAlive()) return menu.guard();
        GuardView view = GUARDS.get(viewer.getUUID());
        if (view == null) return null;
        if (viewer.level().getGameTime() - view.seen() > GUARD_LEASE_TICKS) {
            GUARDS.remove(viewer.getUUID());
            return null;
        }
        return viewer.level().getEntity(view.guard()) instanceof Guard guard && guard.isAlive() ? guard : null;
    }

    /** Viewers with orders or a recruit offer, and anyone whose guard screen is open on this guard (a read-only card must not go stale). */
    private static boolean mayReceive(ServerPlayer viewer, Guard guard) {
        return Authority.allowed(viewer, guard) != 0 || io.github.linusx1402.garrison.command.Recruiting.offered(viewer, guard)
                || viewer.containerMenu instanceof GuardMenu menu && menu.guard() == guard;
    }

    /**
     * One player was blacklisted in {@code settlement}: their open desk of it closes at once and their lease is dropped, so
     * nothing more is pushed to them. A player online who has no such desk open is not told. Returns whether a desk was closed.
     */
    public static boolean closeBoardFor(MinecraftServer server, UUID settlement, UUID player, net.minecraft.network.chat.Component message) {
        ServerPlayer viewer = server.getPlayerList().getPlayer(player);
        BoardView view = BOARDS.get(player);
        if (viewer == null || view == null || !view.settlement().equals(settlement)) return false;
        BOARDS.remove(player);
        GarrisonNetwork.send(viewer, new BoardClosedPayload(view.pos()));
        viewer.sendSystemMessage(message, true);
        return true;
    }

    /**
     * The settlement was dissolved: everyone who has one of its boards open gets the screen closed and {@code message}
     * on the action bar. Their lease is dropped, so nothing is pushed to them afterwards. Returns how many viewers were told.
     */
    public static int closeBoards(MinecraftServer server, UUID settlement, net.minecraft.network.chat.Component message) {
        int told = 0;
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            BoardView view = BOARDS.get(viewer.getUUID());
            if (view == null || !view.settlement().equals(settlement)) continue;
            BOARDS.remove(viewer.getUUID());
            GarrisonNetwork.send(viewer, new BoardClosedPayload(view.pos()));
            viewer.sendSystemMessage(message, true);
            told++;
        }
        return told;
    }

    /** A fresh orders view for everyone who has a guard's orders screen open (the guards' settlement just changed). */
    public static void pushAllGuardViews(MinecraftServer server) {
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            Guard guard = viewedGuard(viewer);
            if (guard == null || !mayReceive(viewer, guard)) continue;
            GarrisonNetwork.send(viewer, new GuardOrdersViewPayload(SnapshotFactory.orders(viewer, guard)));
        }
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % CHECK_INTERVAL == 0) sync(player);
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST.remove(player.getUUID());
            GuardFocusSync.forget(player.getUUID());
            sync(player);
        }
    }

    @SubscribeEvent
    static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            GuardFocusSync.clear(player);
            sync(player);
        }
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST.remove(event.getEntity().getUUID());
        BOARDS.remove(event.getEntity().getUUID());
        GUARDS.remove(event.getEntity().getUUID());
        GuardFocusSync.forget(event.getEntity().getUUID());
        ServerHandlers.forget(event.getEntity().getUUID());
    }
}
