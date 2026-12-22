package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** A guide heading: an item icon, the title in bold accent ink and a thin rule below. Not interactive. */
public class SectionHeader extends AbstractWidget {
    public static final int HEIGHT = 20;
    private static final int ICON = 16;
    private static final int GAP = 4;

    private final Font font;
    private final ItemStack icon;

    public SectionHeader(Font font, int x, int y, int width, ItemStack icon, Component title) {
        super(x, y, width, HEIGHT, title.copy().withStyle(ChatFormatting.BOLD));
        this.font = font;
        this.icon = icon;
        this.active = false;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        graphics.item(icon, getX(), getY());
        graphics.text(font, clipped(), getX() + ICON + GAP, getY() + 4, Theme.HEADING, false);
        graphics.fill(getX(), getY() + HEIGHT - 2, getX() + getWidth(), getY() + HEIGHT - 1, Theme.HEADING & 0x80FFFFFF);
    }

    private net.minecraft.util.FormattedCharSequence clipped() {
        int room = getWidth() - ICON - GAP;
        return font.width(getMessage()) <= room ? getMessage().getVisualOrderText()
                : net.minecraft.client.gui.components.ComponentRenderUtils.clipText(getMessage(), font, room);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
