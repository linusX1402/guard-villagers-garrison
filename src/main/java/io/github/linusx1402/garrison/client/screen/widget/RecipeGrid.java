package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.client.screen.help.HelpRecipes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * A crafting recipe drawn like the vanilla table: a 3x3 grid, an arrow and the result. Not interactive except for the item
 * tooltip on hover. Tag slots cycle through their members about once a second. Shapeless recipes carry a small "any order"
 * label. Use {@link #heightFor} to reserve room, then create it with that width; it is {@link #WIDE_WIDTH} wide and
 * {@link #WIDE_HEIGHT} high with the result beside the grid, and when the width is smaller the result sits below the grid.
 */
public class RecipeGrid extends AbstractWidget {
    public static final int SLOT = 18;
    private static final int ARROW_W = 16;
    public static final int GRID = 3 * SLOT;
    /** Width of the wide layout: grid, gap, arrow, gap, result. */
    public static final int WIDE_WIDTH = GRID + 6 + ARROW_W + 6 + SLOT;
    public static final int WIDE_HEIGHT = GRID;
    private static final int NARROW_ROW_GAP = 4;
    private static final long CYCLE_MS = 1000;
    private static final float LABEL_SCALE = 0.75f;
    private static final Identifier SLOT_SPRITE = Theme.sprite("widget/recipe_slot");

    private final Font font;
    private final HelpRecipes.Def recipe;
    private final boolean wide;
    private final Component label = Component.translatable("screen.guardvillagersgarrison.recipe.any_order");
    private final boolean labelBeside;

    public RecipeGrid(Font font, int x, int y, int width, HelpRecipes.Def recipe) {
        super(x, y, width, heightFor(font, width, recipe), Component.empty());
        this.font = font;
        this.recipe = recipe;
        this.wide = width >= WIDE_WIDTH;
        this.labelBeside = !wide && width >= GRID + 4 + labelWidth(font);
        this.active = false;
        setMessage(narration());
    }

    private static int labelWidth(Font font) {
        return (int) Math.ceil(font.width(Component.translatable("screen.guardvillagersgarrison.recipe.any_order")) * LABEL_SCALE);
    }

    /** Height this widget needs at this width. */
    public static int heightFor(Font font, int width, HelpRecipes.Def recipe) {
        if (width >= WIDE_WIDTH) return WIDE_HEIGHT;
        int h = GRID + NARROW_ROW_GAP + SLOT;
        if (recipe.shapeless() && width < GRID + 4 + labelWidth(font)) h += 2 + 7;
        return h;
    }

    // --- layout, relative to the widget's top-left ---

    private int resultX() {
        return wide ? GRID + 6 + ARROW_W + 6 : ARROW_W + 6;
    }

    private int resultY() {
        return wide ? (GRID - SLOT) / 2 : GRID + NARROW_ROW_GAP;
    }

    private int arrowX() {
        return wide ? GRID + 6 : 0;
    }

    private int arrowY() {
        return resultY() + (SLOT - 9) / 2;
    }

    private int labelX() {
        if (wide) return GRID + 4;
        return labelBeside ? GRID + 4 : 0;
    }

    private int labelY() {
        if (wide) return arrowY() - 12;
        return labelBeside ? 0 : resultY() + SLOT + 2;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        long step = Util.getMillis() / CYCLE_MS;
        int ox = getX(), oy = getY();
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                int sx = ox + col * SLOT, sy = oy + row * SLOT;
                graphics.blitSprite(GuiPipeline.TEXTURED, SLOT_SPRITE, sx, sy, SLOT, SLOT);
                if (col >= recipe.width() || row >= recipe.height()) continue;
                ItemStack stack = stackFor(recipe.cells().get(row * recipe.width() + col), step, 1);
                if (stack.isEmpty()) continue;
                graphics.item(stack, sx + 1, sy + 1);
            }
        }
        drawArrow(graphics, ox + arrowX(), oy + arrowY());
        int rx = ox + resultX(), ry = oy + resultY();
        graphics.blitSprite(GuiPipeline.TEXTURED, SLOT_SPRITE, rx, ry, SLOT, SLOT);
        ItemStack result = stackFor(recipe.result(), step, recipe.count());
        if (!result.isEmpty()) {
            graphics.item(result, rx + 1, ry + 1);
            graphics.itemDecorations(font, result, rx + 1, ry + 1);
        }
        if (recipe.shapeless()) {
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(ox + labelX(), oy + labelY());
            pose.scale(LABEL_SCALE, LABEL_SCALE);
            graphics.text(font, label.getVisualOrderText(), 0, 0, Theme.MUTED, false);
            pose.popMatrix();
        }
        hoverTooltip(graphics, step);
    }

    private void hoverTooltip(GuiGraphicsExtractor graphics, long step) {
        // Not isHovered(): this widget is inactive, and a vanilla widget only counts as hovered while it is active.
        int mx = graphics.mouseX();
        int my = graphics.mouseY();
        if (!visible || mx < getX() || my < getY() || mx >= getX() + width || my >= getY() + height) return;
        int lx = mx - getX(), ly = my - getY();
        ItemStack stack = ItemStack.EMPTY;
        if (inside(lx, ly, resultX(), resultY())) {
            stack = stackFor(recipe.result(), step, recipe.count());
        } else if (lx >= 0 && ly >= 0 && lx < GRID && ly < GRID) {
            int col = lx / SLOT, row = ly / SLOT;
            if (col < recipe.width() && row < recipe.height()) stack = stackFor(recipe.cells().get(row * recipe.width() + col), step, 1);
        }
        if (!stack.isEmpty()) graphics.setTooltipForNextFrame(font, stack, mx, my);
    }

    private static boolean inside(int lx, int ly, int x, int y) {
        return lx >= x && ly >= y && lx < x + SLOT && ly < y + SLOT;
    }

    /** A small pixel arrow pointing right, 16 wide and 9 high, in muted ink. */
    private static void drawArrow(GuiGraphicsExtractor graphics, int x, int y) {
        int c = Theme.MUTED;
        graphics.fill(x, y + 3, x + 10, y + 6, c);
        for (int i = 0; i < 5; i++) graphics.fill(x + 9 + i, y + 4 - i, x + 10 + i, y + 5 + i, c);
        graphics.fill(x + 14, y + 4, x + 15, y + 5, c);
    }

    // --- item lookup (client registries; the recipe definitions only hold ids) ---

    /** The item for a slot id; for a tag, the member that is up this second. */
    private static ItemStack stackFor(String id, long step, int count) {
        if (id.isEmpty()) return ItemStack.EMPTY;
        if (id.startsWith("#")) {
            List<Item> members = members(id.substring(1));
            return members.isEmpty() ? ItemStack.EMPTY : new ItemStack(members.get((int) Math.floorMod(step, (long) members.size())), count);
        }
        Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
        return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, count);
    }

    private static List<Item> members(String tag) {
        List<Item> out = new ArrayList<>();
        for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(TagKey.create(Registries.ITEM, Identifier.parse(tag)))) out.add(h.value());
        return out;
    }

    // --- narration ---

    private static Component name(String id) {
        if (id.startsWith("#")) {
            Identifier tag = Identifier.parse(id.substring(1));
            return Component.translatable("screen.guardvillagersgarrison.recipe.any_of",
                    Component.translatableWithFallback("tag.item." + tag.getNamespace() + "." + tag.getPath().replace('/', '.'),
                            tag.getPath().substring(tag.getPath().lastIndexOf('/') + 1).replace('_', ' ')));
        }
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id))).getHoverName();
    }

    private Component narration() {
        List<Component> parts = new ArrayList<>();
        for (String cell : recipe.cells()) if (!cell.isEmpty()) parts.add(name(cell));
        Component list = Component.empty();
        for (int i = 0; i < parts.size(); i++) list = Component.empty().append(list).append(i == 0 ? Component.empty() : Component.literal(", ")).append(parts.get(i));
        return Component.translatable(recipe.shapeless() ? "screen.guardvillagersgarrison.recipe.narration_shapeless" : "screen.guardvillagersgarrison.recipe.narration",
                name(recipe.result()), list);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(net.minecraft.client.gui.narration.NarratedElementType.TITLE, getMessage());
    }
}
