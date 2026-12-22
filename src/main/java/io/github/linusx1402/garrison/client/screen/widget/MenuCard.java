package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * A big menu or command card: item icon on the left, the label in ink and a grey description below. The
 * description wraps to at most two lines; the card is as tall as it needs ({@link #heightFor}).
 */
public class MenuCard extends Button.Plain {
    private static final int PAD = 5;
    private static final int ICON = 16;
    private static final int MAX_DESC_LINES = 2;
    private static final int MIN_H = 26;

    private final Font font;
    private final ItemStack icon;
    private final List<FormattedCharSequence> description;

    public MenuCard(Font font, int x, int y, int width, ItemStack icon, Component label, Component description, OnPress onPress) {
        super(x, y, width, heightFor(font, width, description), label, onPress, DEFAULT_NARRATION);
        this.font = font;
        this.icon = icon;
        List<FormattedCharSequence> lines = font.split(description, textWidth(width));
        this.description = lines.size() > MAX_DESC_LINES ? lines.subList(0, MAX_DESC_LINES) : lines;
    }

    private static int textWidth(int width) {
        return width - 3 * PAD - ICON;
    }

    /** Height of a card of this width for this description. */
    public static int heightFor(Font font, int width, Component description) {
        int lines = Math.min(MAX_DESC_LINES, Math.max(1, font.split(description, textWidth(width)).size()));
        return Math.max(MIN_H, PAD + 10 + lines * 9 + PAD - 1);
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.CARD.get(active, isHighlighted()), getX(), getY(), getWidth(), getHeight());
        graphics.item(icon, getX() + PAD, getY() + (getHeight() - ICON) / 2);
        int tx = getX() + 2 * PAD + ICON;
        graphics.text(font, message.getVisualOrderText(), tx, getY() + PAD, active ? Theme.TEXT : Theme.MUTED, false);
        for (int i = 0; i < description.size(); i++) {
            graphics.text(font, description.get(i), tx, getY() + PAD + 11 + i * 9, Theme.MUTED, false);
        }
    }
}
