package io.github.linusx1402.garrison.client.screen.help;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.client.screen.widget.InkText;
import io.github.linusx1402.garrison.client.screen.widget.InsetPanel;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * The building blocks of a help section: lead, icon row, numbered steps, key table and inset. Each builder adds its
 * widgets to the host at {@code (x, y)} within width {@code w} and returns the y below, so a section is a chain:
 * <pre>{@code
 * y = HelpWidgets.lead(host, x, y, w, Component.translatable(K + "rank.lead"));
 * y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.EMERALD), label, text);
 * y = HelpWidgets.steps(host, x, y, w, List.of(step1, step2));
 * y = HelpWidgets.keyTable(host, x, y, w, List.of(new HelpWidgets.Key(keyName, what)));
 * y = HelpWidgets.inset(host, x, y, w, Component.translatable(K + "good_to_know"), List.of(bullet1, bullet2));
 * }</pre>
 * Enchantment cards are in {@link HelpEnchantCard}.
 */
public final class HelpWidgets {
    private HelpWidgets() {}

    /** One row of a key table. */
    public record Key(Component key, Component what) {}

    private static InkText text(Host host, int x, int y, int w, Component text, int colour) {
        InkText widget = new InkText(host.font(), x, y, w, text, colour);
        host.add(widget);
        return widget;
    }

    /**
     * The one sentence that opens a section, in normal ink colour.
     * Example: {@code y = HelpWidgets.lead(host, x, y, w, Component.translatable(K + "lead"));}
     */
    public static int lead(Host host, int x, int y, int w, Component text) {
        return y + text(host, x, y, w, text, Theme.TEXT).getHeight() + HelpLayout.GAP_BELOW + 4;
    }

    /**
     * An item icon (16 px) on the left; a bold label and a short wrapped text on the right.
     * Example: {@code y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BELL), Component.literal("Bell"), Component.literal("Rings."));}
     */
    public static int iconRow(Host host, int x, int y, int w, ItemStack icon, Component label, Component text) {
        return iconRow(host, x, y, w, label, text, (ix, iy) -> new HelpIcon(ix, iy, HelpLayout.ICON, icon));
    }

    /**
     * Same, with a GUI sprite (such as {@code Ui.roleIcon(role)}) in place of an item.
     * Example: {@code y = HelpWidgets.iconRow(host, x, y, w, Ui.roleIcon(GuardRole.HOME), Component.literal("Home"), Component.literal("Rests."));}
     */
    public static int iconRow(Host host, int x, int y, int w, Identifier sprite, Component label, Component text) {
        return iconRow(host, x, y, w, label, text, (ix, iy) -> new HelpIcon(ix, iy, HelpLayout.ICON, sprite));
    }

    private static int iconRow(Host host, int x, int y, int w, Component label, Component text, BiFunction<Integer, Integer, HelpIcon> icon) {
        int tx = x + HelpLayout.ICON + HelpLayout.COLUMN_GAP;
        int tw = HelpLayout.textWidth(w, HelpLayout.ICON);
        InkText bold = text(host, tx, y, tw, label.copy().withStyle(ChatFormatting.BOLD), Theme.HEADING);
        InkText body = text(host, tx, y + bold.getHeight(), tw, text, Theme.TEXT);
        int labelLines = bold.getHeight() / InkText.LINE, textLines = body.getHeight() / InkText.LINE;
        int h = HelpLayout.iconRowHeight(labelLines, textLines);
        host.add(icon.apply(x, y + (h - HelpLayout.ICON) / 2));
        return y + h + HelpLayout.GAP_BELOW + 2;
    }

    /**
     * Numbered steps: "1." in a column on the left, wrapped text on the right.
     * Example: {@code y = HelpWidgets.steps(host, x, y, w, List.of(Component.literal("Right-click a guard."), Component.literal("Click the ground.")));}
     */
    public static int steps(Host host, int x, int y, int w, List<Component> steps) {
        Font font = host.font();
        int col = HelpLayout.numberColumn(steps.size(), font.width("0"), font.width("."));
        int tw = HelpLayout.textWidth(w, col);
        for (int i = 0; i < steps.size(); i++) {
            text(host, x, y, col, Component.literal((i + 1) + "."), Theme.HEADING);
            InkText body = text(host, x + col + HelpLayout.COLUMN_GAP, y, tw, steps.get(i), Theme.TEXT);
            y += HelpLayout.rowHeight(body.getHeight() / InkText.LINE, InkText.LINE) + HelpLayout.GAP_BELOW;
        }
        return y + 2;
    }

    /**
     * Two columns: the key in a cap box, then what it does.
     * Example: {@code y = HelpWidgets.keyTable(host, x, y, w, List.of(new HelpWidgets.Key(Component.literal("Right-click"), Component.literal("Select"))));}
     */
    public static int keyTable(Host host, int x, int y, int w, List<Key> rows) {
        Font font = host.font();
        int widest = 0;
        for (Key row : rows) widest = Math.max(widest, font.width(row.key()));
        int col = HelpLayout.keyColumn(widest, w);
        int tw = HelpLayout.textWidth(w, col);
        for (Key row : rows) {
            host.add(new HelpKeyCap(font, x, y, col, row.key()));
            InkText body = text(host, x + col + HelpLayout.COLUMN_GAP, y + 1, tw, row.what(), Theme.TEXT);
            y += HelpLayout.rowHeight(body.getHeight() / InkText.LINE, HelpLayout.CAP_H) + HelpLayout.GAP_BELOW + 2;
        }
        return y + 2;
    }

    /**
     * A framed box (the mod's inset) with a heading and bullet lines.
     * Example: {@code y = HelpWidgets.inset(host, x, y, w, Component.literal("Good to know"), List.of(Component.literal("Costs 5 emeralds.")));}
     */
    public static int inset(Host host, int x, int y, int w, Component title, List<Component> bullets) {
        InsetPanel panel = host.add(new InsetPanel(x, y, w, 0));
        int ix = x + HelpLayout.INSET_PAD, iw = HelpLayout.insetInner(w);
        int cy = y + HelpLayout.INSET_PAD;
        cy += text(host, ix, cy, iw, title, Theme.HEADING).getHeight() + HelpLayout.GAP_BELOW;
        int bw = HelpLayout.textWidth(iw, HelpLayout.BULLET_W - HelpLayout.COLUMN_GAP);
        for (Component bullet : bullets) {
            text(host, ix, cy, HelpLayout.BULLET_W, Component.literal("\u2022"), Theme.HEADING);
            cy += text(host, ix + HelpLayout.BULLET_W, cy, bw, bullet, Theme.TEXT).getHeight() + HelpLayout.GAP_BELOW;
        }
        int h = HelpLayout.insetHeight(cy - y - HelpLayout.INSET_PAD);
        panel.fitHeight(h);
        return y + h + 4;
    }
}
