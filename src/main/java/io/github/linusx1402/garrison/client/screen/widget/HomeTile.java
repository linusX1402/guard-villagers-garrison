package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * A tile of the home page grid: item icon and the page name, at most two lines (a longer name is cut with "…"). The
 * tooltip carries the full name and the description. A button, so keyboard focus and the narrator work as on any card.
 */
public class HomeTile extends Button.Plain {
    private static final int PAD = 4;
    private static final int ICON = 16;
    private static final int GAP = 4;
    private static final int MAX_LINES = 2;

    private final Font font;
    private final ItemStack icon;
    private final List<FormattedCharSequence> lines;

    public HomeTile(Font font, int x, int y, int width, int height, ItemStack icon, Component label, Component description, OnPress onPress) {
        super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
        this.font = font;
        this.icon = icon;
        this.lines = fit(font, label, textWidth(width));
        setTooltip(Tooltip.create(Component.empty().append(label.copy().withStyle(ChatFormatting.BOLD)).append("\n").append(description)));
    }

    /** Width available to the label. */
    public static int textWidth(int tileWidth) {
        return Math.max(1, tileWidth - PAD - ICON - GAP - PAD + 1);
    }

    /** The label wrapped to {@code width}, at most two lines, the last cut with an ellipsis. */
    static List<FormattedCharSequence> fit(Font font, Component label, int width) {
        List<FormattedCharSequence> all = font.split(label, width);
        if (all.size() <= MAX_LINES) return all;
        var parts = font.getSplitter().splitLines(label, width, Style.EMPTY);
        List<FormattedCharSequence> kept = new ArrayList<>(all.subList(0, MAX_LINES - 1));
        FormattedText last = FormattedText.composite(
                font.substrByWidth(parts.get(MAX_LINES - 1), Math.max(1, width - font.width("\u2026"))), FormattedText.of("\u2026"));
        kept.add(Language.getInstance().getVisualOrder(last));
        return kept;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.CARD.get(active, isHighlighted()), getX(), getY(), getWidth(), getHeight());
        graphics.item(icon, getX() + PAD, getY() + (getHeight() - ICON) / 2);
        int colour = active ? Theme.TEXT : Theme.MUTED;
        int tx = getX() + PAD + ICON + GAP;
        int ty = getY() + (getHeight() - lines.size() * 9 + 1) / 2;
        for (int i = 0; i < lines.size(); i++) {
            graphics.text(font, lines.get(i), tx, ty + i * 9, colour, false);
        }
    }
}
