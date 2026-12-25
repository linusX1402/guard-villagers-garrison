package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.BoardPromptPayload;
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
        public void onBoardClosed(io.github.linusx1402.garrison.network.BoardClosedPayload closed) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.gui.screen() instanceof BoardScreen board && board.boardPos().equals(closed.board())) board.onClose();
        }

        @Override
        public void onBoardPrompt(BoardPromptPayload prompt) {
            Minecraft.getInstance().gui.setScreen(new BoardPromptScreen(prompt));
        }

        @Override
        public void onGuardOrdersView(GuardOrdersViewPayload view, boolean open) {
            Minecraft mc = Minecraft.getInstance();
            Screen current = mc.gui.screen();
            // The old orders screen is gone: the guard screen (a container) is the only way to give orders. An "open"
            // view from the server is ignored; refreshes go to the open guard screen.
            if (open) return;
            if (current instanceof GuardScreen guardScreen && guardScreen.guardId() == view.snapshot().guard().entityId()) {
                guardScreen.refresh(view);
            }
        }

        @Override
        public void onPersonalView(io.github.linusx1402.garrison.network.PersonalViewPayload view) {
            PersonalClient.onView(view);
        }

        @Override
        public void onActionResult(ActionResultPayload result) {
            Screen shown = Minecraft.getInstance().gui.screen();
            if (shown instanceof GarrisonScreen screen) screen.showResult(result);
            else if (shown instanceof GuardScreen guardScreen) guardScreen.showResult(result);
        }
    }
}
