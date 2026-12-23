package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * A guide heading: an item icon, the title in bold accent ink and a thin rule below. A collapsible heading also
 * shows a chevron at the right (pointing right when folded, down when open) and toggles on click.
 */
public class SectionHeader extends Button.Plain {
    public static final int HEIGHT = 20;
    private static final int ICON = 16;
    private static final int GAP = 4;
    /** Room the chevron takes at the right end of a collapsible heading. */
    public static final int CHEVRON_ROOM = 10;

    private final Font font;
    private final ItemStack icon;
    /** Null for a plain heading, else whether the section is open. */
    private final Boolean expanded;

    /** A plain, not interactive heading. */
    public SectionHeader(Font font, int x, int y, int width, ItemStack icon, Component title) {
        this(font, x, y, width, icon, title, null, b -> {});
    }

    /** A collapsible heading; {@code onToggle} runs on click. */
    public SectionHeader(Font font, int x, int y, int width, ItemStack icon, Component title, boolean expanded, OnPress onToggle) {
        this(font, x, y, width, icon, title, Boolean.valueOf(expanded), onToggle);
    }

    private SectionHeader(Font font, int x, int y, int width, ItemStack icon, Component title, Boolean expanded, OnPress onPress) {
        super(x, y, width, HEIGHT, title.copy().withStyle(ChatFormatting.BOLD), onPress, DEFAULT_NARRATION);
        this.font = font;
        this.icon = icon;
        this.expanded = expanded;
        this.active = expanded != null;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
        int x = getX();
        int y = getY();
        if (expanded != null && isHighlighted()) graphics.fill(x, y, x + getWidth(), y + HEIGHT - 2, Theme.HEADING & 0x18FFFFFF);
        graphics.item(icon, x, y);
        graphics.text(font, clipped(), x + ICON + GAP, y + 4, Theme.HEADING, false);
        graphics.fill(x, y + HEIGHT - 2, x + getWidth(), y + HEIGHT - 1, Theme.HEADING & 0x80FFFFFF);
        if (expanded != null) chevron(graphics, x + getWidth() - 7, y + 8, expanded);
    }

    /** A small solid triangle centred near (cx, cy): pointing down when open, right when folded. */
    private static void chevron(GuiGraphicsExtractor graphics, int cx, int cy, boolean open) {
        for (int i = 0; i < 4; i++) {
            if (open) graphics.fill(cx - 3 + i, cy - 1 + i, cx + 4 - i, cy + i, Theme.HEADING);
            else graphics.fill(cx - 1 + i, cy - 3 + i, cx + i, cy + 4 - i, Theme.HEADING);
        }
    }

    private net.minecraft.util.FormattedCharSequence clipped() {
        int room = getWidth() - ICON - GAP - (expanded != null ? CHEVRON_ROOM : 0);
        return font.width(getMessage()) <= room ? getMessage().getVisualOrderText()
                : net.minecraft.client.gui.components.ComponentRenderUtils.clipText(getMessage(), font, room);
    }

    @Override
    public void updateWidgetNarration(NarrationElementOutput output) {
        if (expanded == null) output.add(NarratedElementType.TITLE, getMessage());
        else super.updateWidgetNarration(output);
    }
}
