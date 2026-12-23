package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Wrapped text in ink colour, drawn without shadow. Not interactive; narrates its text. Height is lines * 10. */
public class InkText extends AbstractWidget implements LineClipped {
    public static final int LINE = 10;

    private final Font font;
    private int colour;
    private int maxLines = Integer.MAX_VALUE;
    private boolean shadow;
    private List<FormattedCharSequence> lines;
    private int clipTop = Integer.MIN_VALUE;
    private int clipBottom = Integer.MAX_VALUE;

    public InkText(Font font, int x, int y, int width, Component text) {
        this(font, x, y, width, text, Theme.TEXT);
    }

    public InkText(Font font, int x, int y, int width, Component text, int colour) {
        super(x, y, width, 0, text);
        this.font = font;
        this.colour = colour;
        this.active = false;
        wrap();
    }

    private void wrap() {
        lines = font.split(getMessage(), width);
        if (lines.size() > maxLines) {
            // Cut text ends in an ellipsis on its last line; the tooltip carries the whole text.
            var parts = font.getSplitter().splitLines(getMessage(), width, Style.EMPTY);
            var kept = new ArrayList<>(lines.subList(0, maxLines - 1));
            FormattedText last = FormattedText.composite(
                    font.substrByWidth(parts.get(maxLines - 1), Math.max(1, width - font.width("\u2026"))),
                    FormattedText.of("\u2026"));
            kept.add(Language.getInstance().getVisualOrder(last));
            lines = kept;
            setTooltip(Tooltip.create(getMessage()));
        } else {
            setTooltip(null);
        }
        height = Math.max(1, lines.size()) * LINE;
    }

    public InkText colour(int colour) {
        this.colour = colour;
        return this;
    }

    /** Draws the text with a drop shadow (light ink on the dark title bar). */
    public InkText shadow(boolean shadow) {
        this.shadow = shadow;
        return this;
    }

    /** Shows at most this many lines (the rest is cut). */
    public InkText maxLines(int maxLines) {
        this.maxLines = Math.max(1, maxLines);
        wrap();
        return this;
    }

    @Override
    public void clipTo(int top, int bottom) {
        this.clipTop = top;
        this.clipBottom = bottom;
    }

    @Override
    public void setMessage(Component message) {
        super.setMessage(message);
        wrap();
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        for (int i = 0; i < lines.size(); i++) {
            int ly = getY() + i * LINE;
            if (ly < clipTop || ly + LINE > clipBottom) continue;
            graphics.text(font, lines.get(i), getX(), ly, colour, shadow);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
