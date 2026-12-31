package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.highlight.GuardHighlight;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The Highlight button: a small spectral arrow right next to the guard's name. Clicking makes the guard glow for a few
 * seconds (client side, no packet). Greyed out with the reason as its tooltip while the guard is not near.
 */
final class HighlightIcon extends AbstractWidget {
    static final int SIZE = 11;
    private static final String K = "screen.guardvillagersgarrison.guard.";
    private final ItemStack stack = new ItemStack(Items.SPECTRAL_ARROW);
    private final int entityId;
    private final boolean near;

    HighlightIcon(int x, int y, int entityId) {
        super(x, y, SIZE, SIZE, Component.translatable(K + "card.highlight"));
        this.entityId = entityId;
        this.near = GuardPanel.nearClient(entityId);
        setTooltip(Tooltip.create(Component.translatable(K + (near ? "highlight.tip" : "highlight.far"))));
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (near && GuardPanel.nearClient(entityId)) GuardHighlight.highlight(entityId);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        if (near && isHovered() || isFocused()) graphics.fill(getX() - 1, getY() - 1, getX() + SIZE + 1, getY() + SIZE + 1, 0x55FFFFFF);
        graphics.pose().pushMatrix();
        graphics.pose().translate(getX(), getY());
        graphics.pose().scale(SIZE / 16F, SIZE / 16F);
        graphics.item(stack, 0, 0);
        graphics.pose().popMatrix();
        if (!near) graphics.fill(getX(), getY(), getX() + SIZE, getY() + SIZE, 0x99B8A98A);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
