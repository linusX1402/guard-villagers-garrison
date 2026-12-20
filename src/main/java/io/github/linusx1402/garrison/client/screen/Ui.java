package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardRole;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/** Layout helpers shared by the screens. Widths come from measured text; nothing is cut except unbounded names. */
final class Ui {
    static final int BUTTON_H = 16;
    static final int ROW_PITCH = 18;
    private static final int PAD = 12;

    private Ui() {}

    /** One button of a {@link #buttons} row. */
    record Btn(Component label, boolean enabled, @Nullable Component whyNot, Button.OnPress onPress) {
        Btn(Component label, Button.OnPress onPress) {
            this(label, true, null, onPress);
        }
    }

    static Button button(Component label, int x, int y, int w, int h, Button.OnPress onPress) {
        return Button.builder(label, onPress).bounds(x, y, w, h).build();
    }

    /** A button that stays selected-looking: inactive, underlined, and narrated as selected. */
    static Button selected(Component label, int x, int y, int w, int h) {
        Button b = Button.builder(label.copy().withStyle(ChatFormatting.UNDERLINE), x2 -> {})
                .bounds(x, y, w, h)
                .createNarration(s -> Component.translatable("screen.guardvillagersgarrison.selected", label)).build();
        b.active = false;
        return b;
    }

    /** Wrapped text. Returns the y below it. */
    static int text(Host host, int x, int y, int w, Component text) {
        MultiLineTextWidget widget = new MultiLineTextWidget(x, y, text, host.font()).setMaxWidth(w);
        host.add(widget);
        return y + widget.getHeight() + 2;
    }

    /**
     * Buttons sized to their labels. They share one row when they fit (spare width spread evenly), otherwise each
     * gets a row of its own at full width. Returns the y below.
     */
    static int buttons(Host host, int x, int y, int w, List<Btn> buttons) {
        Font font = host.font();
        int total = 2 * (buttons.size() - 1);
        for (Btn b : buttons) total += font.width(b.label()) + PAD;
        boolean oneRow = total <= w;
        int spare = oneRow ? (w - total) / buttons.size() : 0;
        int bx = x;
        for (Btn b : buttons) {
            int bw = oneRow ? font.width(b.label()) + PAD + spare : w;
            Button button = button(b.label(), bx, y, bw, BUTTON_H, b.onPress());
            button.active = b.enabled();
            if (!b.enabled() && b.whyNot() != null) button.setTooltip(Tooltip.create(b.whyNot()));
            host.add(button);
            if (oneRow) {
                bx += bw + 2;
            } else {
                y += ROW_PITCH;
            }
        }
        return oneRow ? y + ROW_PITCH : y;
    }

    /** Width a button needs for this label. */
    static int widthFor(Font font, Component label) {
        return font.width(label) + PAD;
    }

    /** The text as is when it fits, else cut with an ellipsis. Only for unbounded names, which also get a tooltip. */
    static FormattedCharSequence fit(Component text, Font font, int width) {
        return font.width(text) <= width ? text.getVisualOrderText() : net.minecraft.client.gui.components.ComponentRenderUtils.clipText(text, font, width);
    }

    static @Nullable Identifier roleIcon(GuardRole role) {
        return switch (role) {
            case UNASSIGNED -> null;
            default -> Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "role/" + role.name().toLowerCase(Locale.ROOT));
        };
    }

    static Component roleName(GuardRole role) {
        return Component.translatable("screen.guardvillagersgarrison.role." + role.name().toLowerCase(Locale.ROOT));
    }

    static String number(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
