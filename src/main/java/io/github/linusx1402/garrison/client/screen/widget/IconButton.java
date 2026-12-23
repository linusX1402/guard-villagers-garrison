package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.network.chat.Component;

/** A small sprite-only button (close, back, trash, scroll). The label is its tooltip and its narration. */
public class IconButton extends Button.Plain {
    public enum Kind {
        CLOSE(Theme.CLOSE),
        BACK(Theme.BACK),
        SCROLL_UP(Theme.SCROLL_UP),
        SCROLL_DOWN(Theme.SCROLL_DOWN),
        TRASH(Theme.TRASH);

        final WidgetSprites sprites;

        Kind(WidgetSprites sprites) {
            this.sprites = sprites;
        }
    }

    private final Kind kind;

    public IconButton(Kind kind, int x, int y, int size, Component label, OnPress onPress) {
        super(x, y, size, size, label, onPress, DEFAULT_NARRATION);
        this.kind = kind;
        setTooltip(Tooltip.create(label));
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
        graphics.blitSprite(GuiPipeline.TEXTURED, kind.sprites.get(active, active && isHighlighted()), getX(), getY(), width, height, active ? 1.0F : 0.4F);
    }
}
