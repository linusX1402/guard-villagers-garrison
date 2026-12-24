package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** A text field that also shows a gold frame around it while it has focus, readable at GUI scale 2 where the vanilla white border is not. */
public class FocusEditBox extends EditBox {
    public FocusEditBox(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        super.extractWidgetRenderState(graphics);
        if (isFocused() && isVisible()) {
            int c = Theme.SELECTED;
            graphics.fill(getX() - 1, getY() - 1, getRight() + 1, getY(), c);
            graphics.fill(getX() - 1, getBottom(), getRight() + 1, getBottom() + 1, c);
            graphics.fill(getX() - 1, getY(), getX(), getBottom(), c);
            graphics.fill(getRight(), getY(), getRight() + 1, getBottom(), c);
        }
    }
}
