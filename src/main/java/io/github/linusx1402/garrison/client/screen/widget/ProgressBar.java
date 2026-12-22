package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** A non-interactive bar filled to a fraction, with an optional centred label. The narration says what it shows. */
public class ProgressBar extends AbstractWidget {
    private final Font font;
    private final double fraction;
    private final @Nullable Component label;

    public ProgressBar(Font font, int x, int y, int width, int height, double fraction, @Nullable Component label, Component narration) {
        super(x, y, width, height, narration);
        this.font = font;
        this.fraction = Math.max(0, Math.min(1, fraction));
        this.label = label;
        this.active = false;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.BAR_BACKGROUND, getX(), getY(), width, height);
        int filled = (int) Math.round(width * fraction);
        if (filled > 0) {
            // The fill is a nine-slice; clipping it at the fraction keeps its right edge square.
            graphics.enableScissor(getX(), getY(), getX() + filled, getY() + height);
            graphics.blitSprite(GuiPipeline.TEXTURED, Theme.BAR_FILL, getX(), getY(), width, height);
            graphics.disableScissor();
        }
        if (label != null) {
            graphics.text(font, label.getVisualOrderText(), getX() + (width - font.width(label)) / 2, getY() + (height - 8) / 2 + 1, Theme.TEXT, false);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
