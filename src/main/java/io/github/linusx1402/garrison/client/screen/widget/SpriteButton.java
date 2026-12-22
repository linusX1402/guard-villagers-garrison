package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A button drawn from the mod's sprites. The variant picks the colour set; an optional item or sprite icon sits on
 * the left and the label is centred in the rest (or left aligned). A disabled button may carry a reason as tooltip.
 */
public class SpriteButton extends Button.Plain {
    public enum Variant {
        NORMAL(Theme.BUTTON),
        GREEN(Theme.BUTTON_GREEN),
        RED(Theme.BUTTON_RED),
        GREY(Theme.BUTTON_GREY);

        final WidgetSprites sprites;

        Variant(WidgetSprites sprites) {
            this.sprites = sprites;
        }
    }

    private static final int ICON = 16;
    private static final int PAD = 4;

    private final Font font;
    private final Variant variant;
    private @Nullable ItemStack itemIcon = null;
    private @Nullable Identifier spriteIcon = null;
    private boolean leftAligned;
    private boolean selected;

    public SpriteButton(Font font, int x, int y, int width, int height, Component label, OnPress onPress) {
        this(font, x, y, width, height, label, Variant.NORMAL, onPress);
    }

    public SpriteButton(Font font, int x, int y, int width, int height, Component label, Variant variant, OnPress onPress) {
        super(x, y, width, height, label, onPress, DEFAULT_NARRATION);
        this.font = font;
        this.variant = variant;
    }

    public SpriteButton icon(ItemStack stack) {
        this.itemIcon = stack;
        this.spriteIcon = null;
        return this;
    }

    public SpriteButton icon(Identifier sprite) {
        this.spriteIcon = sprite;
        this.itemIcon = null;
        return this;
    }

    public SpriteButton leftAligned(boolean leftAligned) {
        this.leftAligned = leftAligned;
        return this;
    }

    /** Marks the button as the current choice: drawn pressed-looking, not clickable. */
    public SpriteButton selected() {
        this.selected = true;
        this.active = false;
        return this;
    }

    /** Explains why the button is disabled (shown as tooltip). */
    public SpriteButton whyNot(@Nullable Component reason) {
        setTooltip(reason == null ? null : Tooltip.create(reason));
        return this;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
        boolean lit = selected || (active && isHighlighted());
        Identifier sprite = variant.sprites.get(active || selected, lit);
        graphics.blitSprite(GuiPipeline.TEXTURED, sprite, getX(), getY(), getWidth(), getHeight());
        int left = getX() + PAD;
        int right = getX() + getWidth() - PAD;
        boolean hasIcon = itemIcon != null || spriteIcon != null;
        if (hasIcon) {
            int iy = getY() + (getHeight() - ICON) / 2;
            if (itemIcon != null) graphics.item(itemIcon, left, iy);
            else graphics.blitSprite(GuiPipeline.TEXTURED, spriteIcon, left, iy, ICON, ICON);
            left += ICON + PAD;
        }
        Component label = message;
        boolean red = variant == Variant.RED && active;
        int colour = red ? Theme.TITLE : active || selected ? Theme.TEXT : Theme.MUTED;
        int textW = font.width(label);
        int tx = leftAligned || hasIcon && textW > right - left ? left : left + Math.max(0, (right - left - textW) / 2);
        graphics.text(font, label.getVisualOrderText(), tx, getY() + (getHeight() - 8) / 2, colour, red);
    }
}
