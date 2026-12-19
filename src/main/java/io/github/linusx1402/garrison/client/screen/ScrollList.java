package io.github.linusx1402.garrison.client.screen;

import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * A scrollable column of selectable rows built from plain buttons, so keyboard focus and narration come from
 * vanilla. Only the visible rows exist as widgets; the offset lives in the screen's map and survives rebuilds.
 */
final class ScrollList {
    record Row(List<Component> lines, List<Component> tooltip, @Nullable Identifier icon, boolean selected, Runnable onSelect) {
        Component narration() {
            Component all = lines.get(0);
            for (int i = 1; i < lines.size(); i++) all = Component.translatable("screen.guardvillagersgarrison.row_narration", all, lines.get(i));
            return all;
        }
    }

    private static final int ARROW_W = 11;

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

    private int offset() {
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

    void build(Host host) {
        int offset = offset();
        offsets.put(key, offset);
        boolean scrollable = rows.size() > visible();
        int rw = scrollable ? w - ARROW_W : w;
        for (int i = 0; i < visible() && offset + i < rows.size(); i++) {
            Row row = rows.get(offset + i);
            host.add(new RowButton(x, y + i * rowH, rw, rowH - 1, row, host.font(), b -> row.onSelect().run()));
        }
        if (scrollable) {
            Button up = Button.builder(Component.literal("^"), b -> scrollBy(-1, host))
                    .bounds(x + rw + 1, y, ARROW_W - 1, 12)
                    .createNarration(s -> Component.translatable("screen.guardvillagersgarrison.scroll_up")).build();
            up.active = offset > 0;
            Button down = Button.builder(Component.literal("v"), b -> scrollBy(1, host))
                    .bounds(x + rw + 1, y + h - 12, ARROW_W - 1, 12)
                    .createNarration(s -> Component.translatable("screen.guardvillagersgarrison.scroll_down")).build();
            down.active = offset + visible() < rows.size();
            host.add(up);
            host.add(down);
        }
    }
}
