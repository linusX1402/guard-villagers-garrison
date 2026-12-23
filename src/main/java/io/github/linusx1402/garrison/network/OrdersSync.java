package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Keeps each ranked orders scroll holder's {@link OrdersTerritoryPayload} current. A payload goes out only when it differs
 * from the last one sent, so polling is cheap; changes to territories also call {@link #refreshAll}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class OrdersSync {
    /** Checking twice a second finds equip and hotbar changes, which have no server event of their own. */
    private static final int CHECK_INTERVAL = 10;
    private static final Map<UUID, OrdersTerritoryPayload> LAST = new HashMap<>();

    private OrdersSync() {}

    public static void sync(ServerPlayer player) {
        OrdersTerritoryPayload now = SnapshotFactory.orders(player);
        OrdersTerritoryPayload before = LAST.getOrDefault(player.getUUID(), OrdersTerritoryPayload.EMPTY);
        if (now.equals(before)) return;
        if (now.isEmpty()) LAST.remove(player.getUUID()); else LAST.put(player.getUUID(), now);
        GarrisonNetwork.send(player, now);
    }

    public static void refreshAll(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) sync(player);
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && player.tickCount % CHECK_INTERVAL == 0) sync(player);
    }

    @SubscribeEvent
    static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LAST.remove(player.getUUID());
            sync(player);
        }
    }

    @SubscribeEvent
    static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player);
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST.remove(event.getEntity().getUUID());
        ServerHandlers.forget(event.getEntity().getUUID());
    }
}
