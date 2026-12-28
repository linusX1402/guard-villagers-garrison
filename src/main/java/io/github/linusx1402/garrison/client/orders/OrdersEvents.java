package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.network.ClientHooks;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.List;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import tallestegg.guardvillagers.common.entities.Guard;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/** Wires the orders scroll client into the game: key mapping, server listener, scroll and click interception, tick. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class OrdersEvents {
    private OrdersEvents() {}

    @SubscribeEvent
    static void registerKeys(RegisterKeyMappingsEvent event) {
        event.registerCategory(OrdersClient.CATEGORY);
        event.register(OrdersClient.HEIGHT_KEY);
        event.register(OrdersClient.RENAME_KEY);
        event.register(io.github.linusx1402.garrison.client.screen.PersonalClient.OPEN_KEY);
    }

    @SubscribeEvent
    static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            ClientHooks.addListener(OrdersClient.INSTANCE);
            ClientHooks.addListener(io.github.linusx1402.garrison.client.RideBlockersState.INSTANCE);
        });
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        OrdersClient.INSTANCE.onClientTick();
        io.github.linusx1402.garrison.client.screen.PersonalClient.onClientTick();
        while (OrdersClient.RENAME_KEY.consumeClick()) OrdersClient.INSTANCE.onRenameKey();
        scanTick();
    }

    /** Only fired without a screen open, so screens keep their scrolling. Only claims scrolls that mean something. */
    @SubscribeEvent
    static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        int wheel = event.getAccumulatedScrollY() == 0 ? -event.getAccumulatedScrollX() : event.getAccumulatedScrollY();
        Runnable action = OrdersClient.INSTANCE.scrollAction(wheel, mc.player.isShiftKeyDown(), OrdersClient.HEIGHT_KEY.isDown(),
                mc.hasControlDown());
        if (action != null) {
            action.run();
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.isUseItem() || mc.player == null || !mc.player.getItemInHand(event.getHand()).is(ModItems.ORDERS_SCROLL.get())) return;
        if (OrdersClient.INSTANCE.onUse(mc.getDeltaTracker().getGameTimeDeltaPartialTick(false))) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    /**
     * Right-click on a guard with the scroll in the main hand: the client asks the server to select it. Runs before the
     * common gesture handler, which consumes the click.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onGuardInteract(PlayerInteractEvent.EntityInteract event) {
        if (!event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND) return;
        Guard guard = Mounts.guardBehind(event.getTarget());
        if (guard == null || OrdersClient.INSTANCE.guards.freeSeat(event.getTarget())) return;
        Player player = event.getEntity();
        if (player.isShiftKeyDown() || !player.getMainHandItem().is(ModItems.ORDERS_SCROLL.get())) return;
        OrdersClient.INSTANCE.guards.onGuardClicked(guard);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        OrdersClient.INSTANCE.onLogout();
    }

    /** Keeps the standable cache warm, only while a ready scroll is held; drops it when the scroll goes away. */
    private static void scanTick() {
        Minecraft mc = Minecraft.getInstance();
        OrdersClient.Held held = mc.player == null || mc.level == null ? null : OrdersClient.INSTANCE.held();
        if (held == null || !held.ready()) {
            PreviewScenes.INSTANCE.reset();
            return;
        }
        List<Area> order = PreviewScenes.scanOrder(OrdersClient.INSTANCE.candidateArea(), held.active(), held.all());
        StandableCache.INSTANCE.tick(mc.level, mc.player.getX(), mc.player.getZ(), mc.level.getGameTime(), order);
    }
}
