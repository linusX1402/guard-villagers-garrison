package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.BoardViewPayload;
import io.github.linusx1402.garrison.network.ClientHooks;
import io.github.linusx1402.garrison.network.ClientListener;
import io.github.linusx1402.garrison.network.GuardOrdersViewPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Client only: opens and refreshes the board and orders screens from the server's snapshots. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class ScreenClientEvents {
    private ScreenClientEvents() {}

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ClientHooks.addListener(new Listener()));
    }

    private static final class Listener implements ClientListener {
        @Override
        public void onBoardView(BoardViewPayload view, boolean open) {
            Minecraft mc = Minecraft.getInstance();
            Screen current = mc.gui.screen();
            if (open) {
                mc.gui.setScreen(new BoardScreen(view));
            } else if (current instanceof BoardScreen board && board.boardPos().equals(view.boardPos())) {
                board.refresh(view);
            }
        }

        @Override
        public void onGuardOrdersView(GuardOrdersViewPayload view, boolean open) {
            Minecraft mc = Minecraft.getInstance();
            Screen current = mc.gui.screen();
            if (open) {
                mc.gui.setScreen(new GuardOrdersScreen(view));
            } else if (current instanceof GuardOrdersScreen orders && orders.guardId() == view.snapshot().guard().entityId()) {
                orders.refresh(view);
            }
        }

        @Override
        public void onActionResult(ActionResultPayload result) {
            if (Minecraft.getInstance().gui.screen() instanceof GarrisonScreen screen) screen.showResult(result);
        }
    }
}
