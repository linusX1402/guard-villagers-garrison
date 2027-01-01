package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.network.CostLine;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Util;
import net.minecraft.locale.Language;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * One cost line of an upgrade: an item icon (a tag shows the items of the tag one after the other), "have/needed" in
 * red when the player is short, and the item or tag name. The numbers carry the meaning as well as the colour.
 */
public class CostRow extends AbstractWidget {
    public static final int HEIGHT = 18;
    private static final int ICON = 16;
    private static final int GAP = 3;

    private final Font font;
    private final CostLine line;
    private final List<ItemStack> icons;
    private final Component name;
    private final Component amount;

    public CostRow(Font font, int x, int y, int width, CostLine line) {
        super(x, y, width, HEIGHT, Component.empty());
        this.font = font;
        this.line = line;
        this.icons = icons(line);
        this.name = name(line);
        this.amount = Component.literal(line.have() + "/" + line.count());
        setMessage(Component.translatable("screen.guardvillagersgarrison.board.land.cost.narration", amount, name));
    }

    private static List<ItemStack> icons(CostLine line) {
        if (!line.tag()) {
            Item item = BuiltInRegistries.ITEM.getValue(line.id());
            return List.of(new ItemStack(item));
        }
        return BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, line.id()))
                .map(set -> set.stream().map(h -> new ItemStack(h.value())).toList())
                .orElse(List.of());
    }

    /** The item's name, or the tag's name (the vanilla {@code tag.item.*} key, else the path of the id). */
    private static Component name(CostLine line) {
        if (!line.tag()) return new ItemStack(BuiltInRegistries.ITEM.getValue(line.id())).getHoverName();
        Identifier id = line.id();
        String key = "tag.item." + id.getNamespace() + "." + id.getPath().replace('/', '.');
        if (Language.getInstance().has(key)) return Component.translatable(key);
        String path = id.getPath().substring(id.getPath().lastIndexOf('/') + 1).replace('_', ' ');
        return Component.literal(path);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        if (!icons.isEmpty()) {
            ItemStack icon = icons.get((int) (Util.getMillis() / 1000 % icons.size()));
            graphics.item(icon, getX(), getY() + 1);
        }
        int tx = getX() + ICON + GAP;
        int room = getWidth() - ICON - GAP;
        boolean lacking = line.have() < line.count();
        Component text = Component.empty().append(amount).append(" ").append(name);
        var cut = font.width(text) <= room ? text.getVisualOrderText() : ComponentRenderUtils.clipText(text, font, room);
        graphics.text(font, cut, tx, getY() + (HEIGHT - 8) / 2, lacking ? Theme.NEGATIVE : Theme.TEXT, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
