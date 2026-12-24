package io.github.linusx1402.garrison.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.client.orders.OrdersClient;
import io.github.linusx1402.garrison.network.PersonalAction;
import io.github.linusx1402.garrison.network.PersonalActionPayload;
import io.github.linusx1402.garrison.network.PersonalViewPayload;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * The client end of the Personal Guards screen (M4-S4): the key (J, rebindable, in the Garrison Orders category), the open
 * request and the last view. No business logic: the server decides everything and builds every view.
 *
 * <p>Pressing the key sends {@code Refresh} and remembers that the player asked. The first view that arrives while the
 * request is fresh opens the screen; a view that arrives with no screen and no fresh request is stale and ignored. While the
 * screen is open it asks again every {@link PersonalGuardsScreen#REFRESH_TICKS} ticks, so a closed screen stops refreshing.
 */
public final class PersonalClient {
    public static final KeyMapping OPEN_KEY = new KeyMapping("key." + GarrisonMod.MOD_ID + ".personal_screen", InputConstants.KEY_J,
            OrdersClient.CATEGORY);

    /** How long an open request stays valid, in client ticks. */
    private static final int REQUEST_TICKS = 100;

    private static int requestedAt = Integer.MIN_VALUE;
    private static int ticks;

    private PersonalClient() {}

    /** Called every client tick by the event class that owns the key mappings. */
    public static void onClientTick() {
        ticks++;
        Minecraft mc = Minecraft.getInstance();
        // Presses made while a screen is open belong to that screen: drop them, so one cannot pile up and fire later.
        while (OPEN_KEY.consumeClick()) {
            if (mc.player != null && mc.level != null && mc.gui.screen() == null) requestOpen();
        }
    }

    /** Asks the server for a view; the screen opens when it arrives. */
    public static void requestOpen() {
        requestedAt = ticks;
        ClientPacketDistributor.sendToServer(new PersonalActionPayload(new PersonalAction.Refresh()));
    }

    /** A view arrived: refresh the open screen, or open it when the player just asked. Anything else is stale. */
    public static void onView(PersonalViewPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        Screen current = mc.gui.screen();
        if (current instanceof PersonalGuardsScreen screen) {
            screen.refresh(payload.view());
        } else if (current == null && ticks - requestedAt <= REQUEST_TICKS) {
            requestedAt = Integer.MIN_VALUE;
            mc.gui.setScreen(new PersonalGuardsScreen(payload.view()));
        }
    }
}
