package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A non-interactive list row on the inset sprite: a player head item and the (clipped) name. Leave room on the right for a button. */
public class PlayerRow extends AbstractWidget {
    public static final int HEIGHT = 20;

    private final Font font;
    private final int reserved;
    private final ItemStack head = new ItemStack(Items.PLAYER_HEAD);

    public PlayerRow(Font font, int x, int y, int width, Component name, int reservedRight) {
        super(x, y, width, HEIGHT, name);
        this.font = font;
        this.reserved = reservedRight;
        this.active = false;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.INSET, getX(), getY(), width, height);
        graphics.item(head, getX() + 3, getY() + 2);
        int tx = getX() + 23;
        int room = width - 23 - reserved;
        var text = font.width(getMessage()) <= room ? getMessage().getVisualOrderText() : ComponentRenderUtils.clipText(getMessage(), font, room);
        graphics.text(font, text, tx, getY() + (height - 8) / 2, Theme.TEXT, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
