package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.client.orders.PreviewScenes;
import io.github.linusx1402.garrison.client.orders.StandableCache;
import io.github.linusx1402.garrison.network.ClientCache;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

/** Client only: forgets the server's snapshots when the connection ends. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class ClientNetworkEvents {
    private ClientNetworkEvents() {}

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientCache.clear();
        RideBlockersState.clearAll();
        StandableCache.INSTANCE.clear();
        PreviewScenes.INSTANCE.reset();
    }
}
