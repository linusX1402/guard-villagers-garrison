package io.github.linusx1402.garrison.client.screen.help;

import io.github.linusx1402.garrison.client.screen.widget.LineClipped;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** A decorative item icon or GUI sprite of {@code size} pixels (16 = normal). Not interactive; narrates nothing (the text beside it does). */
final class HelpIcon extends AbstractWidget implements LineClipped {
    private final ItemStack stack;
    private final Identifier sprite;
    private int clipTop = Integer.MIN_VALUE;
    private int clipBottom = Integer.MAX_VALUE;

    HelpIcon(int x, int y, int size, ItemStack stack) {
        super(x, y, size, size, Component.empty());
        this.stack = stack;
        this.sprite = null;
        this.active = false;
    }

    HelpIcon(int x, int y, int size, Identifier sprite) {
        super(x, y, size, size, Component.empty());
        this.stack = ItemStack.EMPTY;
        this.sprite = sprite;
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
        if (sprite != null) {
            graphics.blitSprite(GuiPipeline.TEXTURED, sprite, getX(), getY(), width, height);
            return;
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(getX(), getY());
        graphics.pose().scale(width / 16F, height / 16F);
        graphics.item(stack, 0, 0);
        graphics.pose().popMatrix();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}
}
