package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** A requirement line: a tick in a circle when met, an empty circle when not, then wrapped text (muted when not met). */
public class CheckLine extends AbstractWidget implements LineClipped {
    private static final int ICON = 9;
    private static final int GAP = 3;

    private final Font font;
    private final boolean met;
    private final List<FormattedCharSequence> lines;
    private int clipTop = Integer.MIN_VALUE;
    private int clipBottom = Integer.MAX_VALUE;

    public CheckLine(Font font, int x, int y, int width, boolean met, Component text) {
        super(x, y, width, 0, Component.translatable(met ? "screen.guardvillagersgarrison.check.met" : "screen.guardvillagersgarrison.check.unmet", text));
        this.font = font;
        this.met = met;
        this.lines = font.split(text, width - ICON - GAP);
        this.height = Math.max(ICON, Math.max(1, lines.size()) * InkText.LINE);
        this.active = false;
    }

    @Override
    public void clipTo(int top, int bottom) {
        this.clipTop = top;
        this.clipBottom = bottom;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        if (getY() >= clipTop && getY() + ICON <= clipBottom) graphics.blitSprite(GuiPipeline.TEXTURED, met ? Theme.CHECK : Theme.EMPTY, getX(), getY(), ICON, ICON);
        int colour = met ? Theme.TEXT : Theme.MUTED;
        for (int i = 0; i < lines.size(); i++) {
            int ly = getY() + i * InkText.LINE;
            if (ly >= clipTop && ly + InkText.LINE <= clipBottom) graphics.text(font, lines.get(i), getX() + ICON + GAP, ly, colour, false);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
