package io.github.linusx1402.garrison.client.screen.help;

import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.client.screen.widget.LineClipped;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** The key name of a key table row, in a small box like a key cap. Narrates the key name. */
final class HelpKeyCap extends AbstractWidget implements LineClipped {
    private final Font font;
    private int clipTop = Integer.MIN_VALUE;
    private int clipBottom = Integer.MAX_VALUE;

    HelpKeyCap(Font font, int x, int y, int width, Component key) {
        super(x, y, width, HelpLayout.CAP_H, key);
        this.font = font;
        this.active = false;
    }

    @Override
    public void clipTo(int top, int bottom) {
        clipTop = top;
        clipBottom = bottom;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        if (getY() < clipTop || getY() + height > clipBottom) return;
        graphics.fill(getX(), getY(), getX() + width, getY() + height, 0xFF5A4630);
        graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, 0xFFE3D3AC);
        FormattedCharSequence text = font.split(getMessage(), Math.max(1, width - 2 * HelpLayout.CAP_PAD)).stream().findFirst().orElse(FormattedCharSequence.EMPTY);
        int tx = getX() + Math.max(HelpLayout.CAP_PAD, (width - font.width(text)) / 2);
        graphics.text(font, text, tx, getY() + 2, Theme.HEADING, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
