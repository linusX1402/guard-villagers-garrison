package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.widget.IconButton;
import io.github.linusx1402.garrison.client.screen.widget.Swatch;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A scrollable column of selectable rows built from plain buttons, so keyboard focus and narration come from
 * vanilla. Only the visible rows exist as widgets; the offset lives in the screen's map and survives rebuilds. Space
 * left over after the whole rows shows a part of the next row (at the end of the list: of the row before the first).
 */
final class ScrollList {
    record Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, @Nullable ItemStack item, @Nullable Component badge,
               boolean selected, Runnable onSelect, int swatch, Swatch.@Nullable Shape swatchShape, boolean dim, boolean locked, boolean header,
               boolean following, boolean mounted, @Nullable Compact compact) {
        Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, @Nullable ItemStack item, @Nullable Component badge,
            boolean selected, Runnable onSelect, int swatch, Swatch.@Nullable Shape swatchShape, boolean dim, boolean locked, boolean header) {
            this(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, dim, locked, header, false, false, null);
        }

        /** The same row with the saddle icon (the guard rides its own mount); greyed on a dimmed, unlocked (not loaded) row. */
        Row mounted(boolean mounted) {
            return new Row(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, dim, locked, header, following, mounted, compact);
        }

        /** The same row drawn in the one-line compact style (see {@link Compact}). */
        Row withCompact(Compact compact) {
            return new Row(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, dim, locked, header, following, mounted, compact);
        }

        /** A section header that folds and unfolds its rows when clicked. */
        static Row header(Component text, List<Component> tooltip, Runnable onToggle) {
            return new Row(List.of(text), tooltip, null, null, null, false, onToggle, 0, null, true, false, true);
        }

        /** The same row with the follow icon (the guard follows the viewer). */
        Row following(boolean following) {
            return new Row(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, dim, locked, header, following, mounted, compact);
        }
        Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, @Nullable ItemStack item, @Nullable Component badge,
            boolean selected, Runnable onSelect, int swatch, Swatch.@Nullable Shape swatchShape) {
            this(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, false, false);
        }

        Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, @Nullable ItemStack item, @Nullable Component badge,
            boolean selected, Runnable onSelect, int swatch, Swatch.@Nullable Shape swatchShape, boolean dim) {
            this(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, dim, false, false);
        }

        Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, @Nullable ItemStack item, @Nullable Component badge,
            boolean selected, Runnable onSelect, int swatch, Swatch.@Nullable Shape swatchShape, boolean dim, boolean locked) {
            this(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, dim, locked, false);
        }

        /** Greyed and marked with a small lock: a guard the viewer cannot give orders to. Still selectable. */
        Row asLocked() {
            return new Row(lines, tooltip, icon, item, badge, selected, onSelect, swatch, swatchShape, true, true, header, following, mounted, compact);
        }

        /** A greyed row (every line muted, icon and badge dimmed): a guard that is not loaded. Still selectable. */
        static Row dimmed(List<Component> lines, List<Component> tooltip, boolean selected, Runnable onSelect) {
            return new Row(lines, tooltip, null, null, null, selected, onSelect, 0, null, true, false, false);
        }

        /** A section header: one muted line, lower than a guard row, no icon indent. Not selectable in effect. */
        static Row header(Component text, List<Component> tooltip) {
            return new Row(List.of(text), tooltip, null, null, null, false, () -> {}, 0, null, true, false, true);
        }

        int height(int rowH) {
            return header ? Math.min(rowH, HEADER_H) : rowH;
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

    /** A health bar: how full it is (0 to 1) and its colour. */
    record Bar(float fraction, int colour) {}

    /**
     * The data of a one-line compact guard row: the names (one, or two for a camel pair, front first), the place, whether the guard
     * is stuck and the health bars (none when not loaded; two for a pair, front on top). Drawn by RowButton's own compact path.
     */
    record Compact(List<Component> names, Component place, boolean stuck, List<Bar> bars) {}

    private static final int ARROW_W = 12;
    /** A row cut to less than this is not drawn. */
    private static final int MIN_PART = 4;
    /** A section header row is this high; guard rows are {@code rowH}. */
    static final int HEADER_H = 14;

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

    /** How many rows fit from {@code from} on (at least one while any is left). */
    private int visibleFrom(int from) {
        int used = 0;
        int n = 0;
        for (int i = from; i < rows.size(); i++) {
            int rh = rows.get(i).height(rowH);
            if (used + rh > h && n > 0) break;
            used += rh;
            n++;
        }
        return n;
    }

    /** A row to draw: its visible top and height, and how much of the row is cut off above that. */
    record Slot(int index, int y, int height, int cutTop) {}

    /** The rows that fit from the current offset on, plus the cut one that fills the space left over. */
    List<Slot> slots() {
        int offset = offset();
        int shown = visibleFrom(offset);
        int left = h;
        for (int i = offset; i < offset + shown; i++) left -= rows.get(i).height(rowH);
        List<Slot> slots = new ArrayList<>();
        int yy = y;
        boolean atEnd = offset + shown >= rows.size();
        if (atEnd && offset > 0 && left > MIN_PART) {
            // One pixel of the space is the gap below the cut row.
            slots.add(new Slot(offset - 1, y, left - 1, rows.get(offset - 1).height(rowH) - left));
            yy += left;
        }
        for (int i = offset; i < offset + shown; i++) {
            int rh = rows.get(i).height(rowH);
            slots.add(new Slot(i, yy, rh - 1, 0));
            yy += rh;
        }
        if (!atEnd && left >= MIN_PART) {
            slots.add(new Slot(offset + shown, yy, Math.min(left, rows.get(offset + shown).height(rowH) - 1), 0));
        }
        return slots;
    }

    /** The first row index from which the rest of the list fits (or one row less than the end, at least). */
    private int maxOffset() {
        int used = 0;
        int i = rows.size();
        while (i > 0 && used + rows.get(i - 1).height(rowH) <= h) {
            used += rows.get(i - 1).height(rowH);
            i--;
        }
        return Math.max(0, i);
    }

    int offset() {
        return Math.max(0, Math.min(maxOffset(), offsets.getOrDefault(key, 0)));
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
        else if (sel >= off + visibleFrom(off)) {
            // The first offset from which the selected row is the last one that fits (rows differ in height).
            int used = rows.get(sel).height(rowH);
            int first = sel;
            while (first > 0 && used + rows.get(first - 1).height(rowH) <= h) {
                used += rows.get(first - 1).height(rowH);
                first--;
            }
            offsets.put(key, first);
        }
    }

    void build(Host host) {
        revealSelection();
        int offset = offset();
        offsets.put(key, offset);
        boolean scrollable = maxOffset() > 0;
        int rw = scrollable ? w - ARROW_W : w;
        for (Slot slot : slots()) {
            Row row = rows.get(slot.index());
            host.add(new RowButton(x, slot.y(), rw, slot.height(), row, host.font(), b -> row.onSelect().run())
                    .partOf(row.height(rowH) - 1, slot.cutTop()));
        }
        if (scrollable) {
            Component upLabel = Component.translatable("screen.guardvillagersgarrison.scroll_up");
            Component downLabel = Component.translatable("screen.guardvillagersgarrison.scroll_down");
            IconButton up = new IconButton(IconButton.Kind.SCROLL_UP, x + rw + 2, y, ARROW_W - 2, upLabel, b -> scrollBy(-1, host));
            up.active = offset > 0;
            IconButton down = new IconButton(IconButton.Kind.SCROLL_DOWN, x + rw + 2, y + h - (ARROW_W - 2), ARROW_W - 2, downLabel, b -> scrollBy(1, host));
            down.active = offset < maxOffset();
            host.add(up);
            host.add(down);
        }
    }
}
