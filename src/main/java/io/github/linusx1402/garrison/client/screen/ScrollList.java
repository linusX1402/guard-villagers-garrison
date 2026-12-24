package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.IconButton;
import io.github.linusx1402.garrison.client.screen.widget.Swatch;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A scrollable column of selectable rows built from plain buttons, so keyboard focus and narration come from
 * vanilla. Only the visible rows exist as widgets; the offset lives in the screen's map and survives rebuilds.
 */
final class ScrollList {
    record Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, @Nullable ItemStack item, @Nullable Component badge,
               boolean selected, Runnable onSelect, int swatch, Swatch.@Nullable Shape swatchShape, boolean dim, boolean following) {
        Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, @Nullable ItemStack item, @Nullable Component badge,
            boolean selected, Runnable onSelect, int swatch, Swatch.@Nullable Shape swatchShape, boolean dim) {
            this(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, dim, false);
        }

        /** The same row with the follow icon (the guard follows the viewer). */
        Row following(boolean following) {
            return new Row(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, dim, following);
        }

        Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, @Nullable ItemStack item, @Nullable Component badge,
            boolean selected, Runnable onSelect, int swatch, Swatch.@Nullable Shape swatchShape) {
            this(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, false);
        }

        /** A greyed row (every line muted, icon and badge dimmed): a guard that is not loaded. Still selectable. */
        static Row dimmed(List<Component> lines, List<Component> tooltip, boolean selected, Runnable onSelect) {
            return new Row(lines, tooltip, null, null, null, selected, onSelect, 0, null, true);
        }

        Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, @Nullable ItemStack item, @Nullable Component badge,
            boolean selected, Runnable onSelect) {
            this(lines, tooltip, icon, item, badge, selected, onSelect, 0, null);
        }

        /** A row with a coloured shape swatch in place of an icon. */
        Row(List<Component> lines, List<Component> tooltip, Swatch.Shape shape, int colour, boolean selected, Runnable onSelect) {
            this(lines, tooltip, null, null, null, selected, onSelect, colour, shape);
        }

        Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, boolean selected, Runnable onSelect) {
            this(lines, tooltip, icon, null, null, selected, onSelect);
        }

        Component narration() {
            Component all = lines.get(0);
            for (int i = 1; i < lines.size(); i++) all = Component.translatable("screen.guardvillagersgarrison.row_narration", all, lines.get(i));
            return all;
        }
    }

    private static final int ARROW_W = 12;

    private final String key;
    private final Map<String, Integer> offsets;
    private final int x, y, w, h, rowH;
    private final List<Row> rows;

    ScrollList(String key, Map<String, Integer> offsets, int x, int y, int w, int h, int rowH, List<Row> rows) {
        this.key = key;
        this.offsets = offsets;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.rowH = rowH;
        this.rows = rows;
    }

    int height() {
        return h;
    }

    private int visible() {
        return Math.max(1, h / rowH);
    }

    int offset() {
        int max = Math.max(0, rows.size() - visible());
        return Math.max(0, Math.min(max, offsets.getOrDefault(key, 0)));
    }

    /** @param shift how far the host has scrolled its content up */
    boolean contains(double mx, double my, int shift) {
        return mx >= x && mx < x + w && my + shift >= y && my + shift < y + h;
    }

    void scrollBy(int delta, Host host) {
        int before = offset();
        offsets.put(key, before + delta);
        if (offset() != before) host.rebuild();
        else offsets.put(key, before);
    }

    /**
     * Scrolls the selected row into view when the selection is not the one the last build saw (a click on a map marker,
     * a view that arrived with another guard chosen), and only then, so the player's own scrolling is left alone.
     */
    void revealSelection() {
        int sel = -1;
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).selected()) sel = i;
        String seen = key + "#selected";
        int before = offsets.getOrDefault(seen, -1);
        offsets.put(seen, sel);
        if (sel < 0 || sel == before) return;
        int off = offset();
        if (sel < off) offsets.put(key, sel);
        else if (sel >= off + visible()) offsets.put(key, sel - visible() + 1);
    }

    void build(Host host) {
        revealSelection();
        int offset = offset();
        offsets.put(key, offset);
        boolean scrollable = rows.size() > visible();
        int rw = scrollable ? w - ARROW_W : w;
        for (int i = 0; i < visible() && offset + i < rows.size(); i++) {
            Row row = rows.get(offset + i);
            host.add(new RowButton(x, y + i * rowH, rw, rowH - 1, row, host.font(), b -> row.onSelect().run()));
        }
        if (scrollable) {
            Component upLabel = Component.translatable("screen.guardvillagersgarrison.scroll_up");
            Component downLabel = Component.translatable("screen.guardvillagersgarrison.scroll_down");
            IconButton up = new IconButton(IconButton.Kind.SCROLL_UP, x + rw + 2, y, ARROW_W - 2, upLabel, b -> scrollBy(-1, host));
            up.active = offset > 0;
            IconButton down = new IconButton(IconButton.Kind.SCROLL_DOWN, x + rw + 2, y + h - (ARROW_W - 2), ARROW_W - 2, downLabel, b -> scrollBy(1, host));
            down.active = offset + visible() < rows.size();
            host.add(up);
            host.add(down);
        }
    }
}
