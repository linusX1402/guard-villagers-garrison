package io.github.linusx1402.garrison.client.screen.help;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.client.screen.widget.LineClipped;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Enchantment card (variant A): in an inset, the enchanted book on the left; right of it the bold name, the item type
 * and a one-line explanation; below, the exact values in small grey text. Special rules and conflicts are the tooltip:
 * it shows on hover and on keyboard focus (the card is focusable when it has details), and narration reads the name,
 * type, explanation, values and details, so nothing is mouse-only.
 */
public final class HelpEnchantCard extends AbstractWidget implements LineClipped {
    private static final float VALUE_SCALE = 0.85F;

    private final Font font;
    private final Component name, type, explanation, values;
    private final List<Component> details;
    private final ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
    private final List<FormattedCharSequence> textLines, valueLines;
    private final int textX;
    private int clipTop = Integer.MIN_VALUE;
    private int clipBottom = Integer.MAX_VALUE;

    private HelpEnchantCard(Font font, int x, int y, int w, Component name, Component type, Component explanation, Component values, List<Component> details) {
        super(x, y, w, 0, name);
        this.font = font;
        this.name = name;
        this.type = type;
        this.explanation = explanation;
        this.values = values;
        this.details = details;
        this.textX = HelpLayout.INSET_PAD + HelpLayout.CARD_ICON + HelpLayout.COLUMN_GAP + 2;
        int tw = HelpLayout.textWidth(w - HelpLayout.INSET_PAD, textX - HelpLayout.COLUMN_GAP);
        List<FormattedCharSequence> lines = new ArrayList<>();
        lines.addAll(font.split(name.copy().withStyle(ChatFormatting.BOLD), tw));
        lines.addAll(font.split(type.copy().withColor(Theme.MUTED), tw));
        lines.addAll(font.split(explanation, tw));
        this.textLines = lines;
        this.valueLines = font.split(values, Math.round(HelpLayout.insetInner(w) / VALUE_SCALE));
        this.height = HelpLayout.cardHeight(textLines.size(), valueLines.size());
        this.active = !details.isEmpty();
        if (!details.isEmpty()) {
            Component tip = CommonComponents.joinLines(details);
            setTooltip(Tooltip.create(tip));
        }
    }

    /**
     * Adds a card and returns the y below it.
     * Example: {@code y = HelpEnchantCard.add(host, x, y, w, Component.literal("Brace"), Component.literal("Spear"),
     * Component.literal("Hits harder when the target runs at you."), Component.literal("Up to +3 / +6 / +9 damage"),
     * List.of(Component.literal("No bonus if the target stands still.")));}
     * The values text comes from the code or config (never retyped); details may be empty.
     */
    public static int add(Host host, int x, int y, int w, Component name, Component type, Component explanation, Component values, List<Component> details) {
        HelpEnchantCard card = host.add(new HelpEnchantCard(host.font(), x, y, w, name, type, explanation, values, List.copyOf(details)));
        return y + card.getHeight() + 4;
    }

    @Override
    public void clipTo(int top, int bottom) {
        clipTop = top;
        clipBottom = bottom;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        if (getY() < clipTop || getY() + height > clipBottom) return;
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.INSET, getX(), getY(), width, height);
        if (isFocused()) graphics.outline(getX(), getY(), width, height, Theme.SELECTED);
        graphics.pose().pushMatrix();
        graphics.pose().translate(getX() + HelpLayout.INSET_PAD, getY() + HelpLayout.INSET_PAD);
        graphics.pose().scale(HelpLayout.CARD_ICON / 16F, HelpLayout.CARD_ICON / 16F);
        graphics.item(book, 0, 0);
        graphics.pose().popMatrix();
        int ty = getY() + HelpLayout.INSET_PAD;
        for (int i = 0; i < textLines.size(); i++) graphics.text(font, textLines.get(i), getX() + textX, ty + i * HelpLayout.LINE, Theme.TEXT, false);
        int vy = ty + Math.max(HelpLayout.CARD_ICON, HelpLayout.textHeight(textLines.size())) + 2;
        graphics.pose().pushMatrix();
        graphics.pose().translate(getX() + HelpLayout.INSET_PAD, vy);
        graphics.pose().scale(VALUE_SCALE, VALUE_SCALE);
        for (int i = 0; i < valueLines.size(); i++) graphics.text(font, valueLines.get(i), 0, i * HelpLayout.LINE, Theme.MUTED, false);
        graphics.pose().popMatrix();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, CommonComponents.joinLines(name, type, explanation, values));
        if (!details.isEmpty()) output.add(NarratedElementType.HINT, CommonComponents.joinLines(details));
    }
}
