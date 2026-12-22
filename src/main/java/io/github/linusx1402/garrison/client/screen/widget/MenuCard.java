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
    private static final int PAD = 4;
    private static final int ICON = 24;
    private static final int ICON_GAP = 5;
    private static final int DESC_Y = 12;
    private static final int MAX_DESC_LINES = 2;
    private static final int MIN_H = 28;
    /** Height of a compact card: icon and label only; the description moves to the tooltip. */
    public static final int COMPACT_H = 18;

    private final Font font;
    private final ItemStack icon;
    private final List<FormattedCharSequence> description;
    private final boolean compact;

    public MenuCard(Font font, int x, int y, int width, ItemStack icon, Component label, Component description, OnPress onPress) {
        this(font, x, y, width, icon, label, description, false, onPress);
    }

    /** A compact card is one line tall and shows its description as tooltip, for panels too short for the full cards. */
    public MenuCard(Font font, int x, int y, int width, ItemStack icon, Component label, Component description, boolean compact, OnPress onPress) {
        super(x, y, width, compact ? COMPACT_H : heightFor(font, width, description), label, onPress, DEFAULT_NARRATION);
        this.compact = compact;
        if (compact) setTooltip(net.minecraft.client.gui.components.Tooltip.create(description));
        this.font = font;
        this.icon = icon;
        List<FormattedCharSequence> lines = font.split(description, textWidth(width));
        this.description = lines.size() > MAX_DESC_LINES ? lines.subList(0, MAX_DESC_LINES) : lines;
    }

    private static int textWidth(int width) {
        return width - 2 * PAD - ICON - ICON_GAP;
    }

    /** Height of a card of this width for this description. */
    public static int heightFor(Font font, int width, Component description) {
        int lines = Math.min(MAX_DESC_LINES, Math.max(1, font.split(description, textWidth(width)).size()));
        return Math.max(MIN_H, DESC_Y + lines * 9 + 2);
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.CARD.get(active, isHighlighted()), getX(), getY(), getWidth(), getHeight());
        if (compact) {
            graphics.item(icon, getX() + PAD, getY() + (getHeight() - 16) / 2);
            graphics.text(font, message.getVisualOrderText(), getX() + PAD + 16 + ICON_GAP, getY() + (getHeight() - 8) / 2, active ? Theme.TEXT : Theme.MUTED, false);
            return;
        }
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(getX() + PAD, getY() + (getHeight() - ICON) / 2f);
        pose.scale(1.5f, 1.5f);
        graphics.item(icon, 0, 0);
        pose.popMatrix();
        int tx = getX() + PAD + ICON + ICON_GAP;
        graphics.text(font, message.getVisualOrderText(), tx, getY() + 3, active ? Theme.TEXT : Theme.MUTED, false);
        for (int i = 0; i < description.size(); i++) {
            graphics.text(font, description.get(i), tx, getY() + DESC_Y + i * 9, Theme.MUTED, false);
        }
    }
}
