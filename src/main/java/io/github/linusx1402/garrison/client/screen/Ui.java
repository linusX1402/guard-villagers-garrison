package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.client.screen.widget.InkText;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.model.GuardRole;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Layout helpers shared by the screens. Widths come from measured text; nothing is cut except unbounded names. */
public final class Ui {
    static final int BUTTON_H = 16;
    static final int ROW_PITCH = 18;
    private static final int PAD = 12;
    private static final int ICON_PAD = 20;

    private Ui() {}

    /** The y at which content following a {@link #buttons} row starts, {@link Theme#GAP_AFTER_BUTTON} below its buttons. */
    static int afterButtons(int yBelowButtons) {
        return yBelowButtons - (ROW_PITCH - BUTTON_H) + Theme.GAP_AFTER_BUTTON;
    }

    /** One button of a {@link #buttons} row; the variant picks its colour, the icon (an item) sits on its left. */
    record Btn(Component label, boolean enabled, @Nullable Component whyNot, Button.OnPress onPress,
               SpriteButton.Variant variant, @Nullable ItemStack icon) {
        Btn(Component label, boolean enabled, @Nullable Component whyNot, Button.OnPress onPress) {
            this(label, enabled, whyNot, onPress, SpriteButton.Variant.NORMAL, null);
        }

        Btn(Component label, Button.OnPress onPress) {
            this(label, true, null, onPress);
        }

        Btn variant(SpriteButton.Variant variant) {
            return new Btn(label, enabled, whyNot, onPress, variant, icon);
        }

        Btn icon(ItemStack icon) {
            return new Btn(label, enabled, whyNot, onPress, variant, icon);
        }
    }

    /** "Show blocking blocks" / "Hide blocking blocks": switches the ride-blocker highlight; {@code after} refreshes the screen. */
    static SpriteButton rideBlockersButton(int x, int y, int w, io.github.linusx1402.garrison.client.RideBlockersState.Button mode, Runnable after) {
        boolean hide = mode == io.github.linusx1402.garrison.client.RideBlockersState.Button.HIDE;
        Font font = Minecraft.getInstance().font;
        Component label = Component.translatable(hide ? "screen.guardvillagersgarrison.button.hide_ride_blockers" : "screen.guardvillagersgarrison.button.show_ride_blockers");
        SpriteButton b = new SpriteButton(font, x, y, Math.min(w, widthFor(font, label)), BUTTON_H, label, hide ? SpriteButton.Variant.GREY : SpriteButton.Variant.NORMAL, btn -> {
            io.github.linusx1402.garrison.client.RideBlockersState.toggleNow();
            after.run();
        });
        b.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("screen.guardvillagersgarrison.button.ride_blockers_tip")));
        return b;
    }

    static SpriteButton button(Component label, int x, int y, int w, int h, Button.OnPress onPress) {
        return new SpriteButton(Minecraft.getInstance().font, x, y, w, h, label, onPress);
    }

    /** A button that stays selected-looking: inactive, underlined, and narrated as selected. */
    static Button selected(Component label, int x, int y, int w, int h) {
        SpriteButton b = new SpriteButton(Minecraft.getInstance().font, x, y, w, h, label.copy().withStyle(ChatFormatting.UNDERLINE), x2 -> {}) {
            @Override
            protected MutableComponent createNarrationMessage() {
                return Component.translatable("screen.guardvillagersgarrison.selected", label);
            }
        };
        return b.selected();
    }

    /** Wrapped ink text. Returns the y below it. */
    public static int text(Host host, int x, int y, int w, Component text) {
        return text(host, x, y, w, text, Theme.TEXT);
    }

    /** Like {@link #text} but at most {@code maxLines} lines; cut text ends in an ellipsis, the whole text is the tooltip. */
    public static int text(Host host, int x, int y, int w, Component text, int colour, int maxLines) {
        InkText widget = new InkText(host.font(), x, y, w, text, colour).maxLines(maxLines);
        host.add(widget);
        return y + widget.getHeight() + 2;
    }

    public static int text(Host host, int x, int y, int w, Component text, int colour) {
        InkText widget = new InkText(host.font(), x, y, w, text, colour);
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
        for (Btn b : buttons) total += need(font, b);
        boolean oneRow = total <= w;
        int spare = oneRow ? (w - total) / buttons.size() : 0;
        int bx = x;
        for (Btn b : buttons) {
            int bw = oneRow ? need(font, b) + spare : w;
            SpriteButton button = new SpriteButton(font, bx, y, bw, BUTTON_H, b.label(), b.variant(), b.onPress());
            if (b.icon() != null) button.icon(b.icon());
            button.active = b.enabled();
            if (!b.enabled()) button.whyNot(b.whyNot());
            host.add(button);
            if (oneRow) {
                bx += bw + 2;
            } else {
                y += ROW_PITCH;
            }
        }
        return oneRow ? y + ROW_PITCH : y;
    }

    private static int need(Font font, Btn b) {
        return font.width(b.label()) + (b.icon() != null ? ICON_PAD : 0) + PAD;
    }

    /** Width a button needs for this label. */
    static int widthFor(Font font, Component label) {
        return font.width(label) + PAD;
    }

    /** The text as is when it fits, else cut with an ellipsis. Only for unbounded names, which also get a tooltip. */
    static FormattedCharSequence fit(Component text, Font font, int width) {
        return font.width(text) <= width ? text.getVisualOrderText() : net.minecraft.client.gui.components.ComponentRenderUtils.clipText(text, font, width);
    }

    public static @Nullable Identifier roleIcon(GuardRole role) {
        return switch (role) {
            case UNASSIGNED -> null;
            // The camp roles look like their territory counterparts (no own sprites yet).
            case CAMP -> Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "role/area");
            case CAMP_POST -> Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "role/post");
            case CAMP_ROUTE -> Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "role/patrol");
            default -> Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "role/" + role.name().toLowerCase(Locale.ROOT));
        };
    }

    public static Component roleName(GuardRole role) {
        return Component.translatable("screen.guardvillagersgarrison.role." + role.name().toLowerCase(Locale.ROOT));
    }

    /** A reputation value as a whole number (rounded down), for captions and hints. */
    public static String whole(double value) {
        return String.format(Locale.ROOT, "%d", (long) Math.floor(value));
    }

    static String number(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
