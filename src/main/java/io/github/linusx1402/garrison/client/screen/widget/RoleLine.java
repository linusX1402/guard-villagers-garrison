package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/** A guide entry for one guard role: its sprite, the name in bold ink and a wrapped description. Not interactive. */
public class RoleLine extends AbstractWidget {
    private static final int ICON = 12;
    private static final int GAP = 4;

    private final Font font;
    private final Identifier sprite;
    private final Component name;
    private final List<FormattedCharSequence> lines;

    public RoleLine(Font font, int x, int y, int width, Identifier sprite, Component name, Component description) {
        super(x, y, width, 0, Component.translatable("screen.guardvillagersgarrison.board.help.role_narration", name, description));
        this.font = font;
        this.sprite = sprite;
        this.name = name.copy().withStyle(ChatFormatting.BOLD);
        this.lines = font.split(description, width - ICON - GAP);
        this.height = InkText.LINE + lines.size() * InkText.LINE;
        this.active = false;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        graphics.blitSprite(GuiPipeline.TEXTURED, sprite, getX(), getY() - 1, ICON, ICON);
        int tx = getX() + ICON + GAP;
        graphics.text(font, name.getVisualOrderText(), tx, getY(), Theme.TEXT, false);
        for (int i = 0; i < lines.size(); i++) {
            int ly = getY() + InkText.LINE + i * InkText.LINE;
            graphics.text(font, lines.get(i), tx, ly, Theme.TEXT, false);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
