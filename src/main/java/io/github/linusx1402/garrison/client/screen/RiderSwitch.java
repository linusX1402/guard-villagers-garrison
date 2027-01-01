package io.github.linusx1402.garrison.client.screen;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/**
 * "Front: Ada" and "Back: Bo": two small buttons at the top of a detail column that tell which rider of a camel pair the
 * details show. The shown one looks selected; the other one switches to it.
 */
final class RiderSwitch {
    private static final int H = 16;
    private static final int GAP = 2;
    private static final String K = "screen.guardvillagersgarrison.guard.rider.";

    private RiderSwitch() {}

    /**
     * Adds the two buttons from y down. @param frontName the rider in front, @param backName the rider behind, @param showingFront
     * which one the details show, @param choose gets {@code true} for the front rider, {@code false} for the back one.
     * @return the y below them
     */
    static int build(Host host, int x, int y, int w, String frontName, String backName, boolean showingFront,
                     java.util.function.Consumer<Boolean> choose) {
        int bw = (w - GAP) / 2;
        add(host, x, y, bw, "front", frontName, showingFront, () -> choose.accept(true));
        add(host, x + bw + GAP, y, w - bw - GAP, "back", backName, !showingFront, () -> choose.accept(false));
        return y + H + 3;
    }

    private static void add(Host host, int x, int y, int w, String seat, String name, boolean shown, Runnable onPress) {
        Font font = host.font();
        Component label = Component.translatable(K + seat, name);
        // Names are cut so the seat word always shows.
        String prefix = Component.translatable(K + seat, "").getString();
        int room = w - 8;
        if (font.width(label) > room) {
            int nameRoom = Math.max(0, room - font.width(prefix) - font.width("\u2026"));
            label = Component.translatable(K + seat, font.plainSubstrByWidth(name, nameRoom) + "\u2026");
        }
        if (shown) host.add(Ui.selected(label, x, y, w, H));
        else host.add(Ui.button(label, x, y, w, H, b -> onPress.run()));
    }
}
