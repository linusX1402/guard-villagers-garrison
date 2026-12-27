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

import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** A non-interactive bar filled to a fraction, with an optional centred label. The narration says what it shows. */
public class ProgressBar extends AbstractWidget {
    private static final int INK = 0xFFFFFFFF;
    private static final int OUTLINE = 0xFF2B1E12;
    private final Font font;
    private final DoubleSupplier fraction;
    private final Supplier<@Nullable Component> label;
    private final @Nullable Supplier<Component> narration;

    public ProgressBar(Font font, int x, int y, int width, int height, double fraction, @Nullable Component label, Component narration) {
        this(font, x, y, width, height, () -> Math.max(0, Math.min(1, fraction)), () -> label, narration, null);
    }

    /** A bar that reads its fraction, label and narration afresh each frame, so it follows a value that changes while it is open. */
    public ProgressBar(Font font, int x, int y, int width, int height, DoubleSupplier fraction, Supplier<@Nullable Component> label,
                       Supplier<Component> narration) {
        this(font, x, y, width, height, fraction, label, narration.get(), narration);
    }

    private ProgressBar(Font font, int x, int y, int width, int height, DoubleSupplier fraction, Supplier<@Nullable Component> label,
                        Component narrationNow, @Nullable Supplier<Component> narration) {
        super(x, y, width, height, narrationNow);
        this.font = font;
        this.fraction = fraction;
        this.label = label;
        this.narration = narration;
        this.active = false;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        if (narration != null) setMessage(narration.get());
        double fraction = Math.max(0, Math.min(1, this.fraction.getAsDouble()));
        Component label = this.label.get();
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.BAR_BACKGROUND, getX(), getY(), width, height);
        int filled = (int) Math.round(width * fraction);
        if (filled > 0) {
            // The fill is a nine-slice; clipping it at the fraction keeps its right edge square.
            graphics.enableScissor(getX(), getY(), getX() + filled, getY() + height);
            graphics.blitSprite(GuiPipeline.TEXTURED, Theme.BAR_FILL, getX(), getY(), width, height);
            graphics.disableScissor();
        }
        if (label != null) {
            // Light ink with a dark outline stays readable over the empty and the filled part alike.
            int tx = getX() + (width - font.width(label)) / 2;
            int ty = getY() + (height - 8) / 2 + 1;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (dx != 0 || dy != 0) graphics.text(font, label.getVisualOrderText(), tx + dx, ty + dy, OUTLINE, false);
                }
            }
            graphics.text(font, label.getVisualOrderText(), tx, ty, INK, false);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
