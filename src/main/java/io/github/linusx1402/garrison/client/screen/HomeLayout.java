package io.github.linusx1402.garrison.client.screen;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The arithmetic of the scribe's desk home page (layout "map and tile grid"), free of Minecraft classes. Everything is
 * relative to the top left corner of the content box ({@code w} x {@code h}): the settlement summary on the left (map,
 * name, kind and level, three bars, rank, optionally the next step), the page tiles in two columns on the right (an odd
 * last tile spans both columns, so the grid always looks complete) and the recent activity along the bottom.
 */
public final class HomeLayout {
    public static final int GAP = 6;
    public static final int TILE_GAP = 2;
    public static final int LINE = 10;
    public static final int LINE_PITCH = 11;
    public static final int BAR_H = 9;
    public static final int ACTIVITY_TITLE_H = 12;
    public static final int MIN_LEFT = 112;
    public static final int MIN_RIGHT = 142;
    public static final int MIN_TILE_H = 22;
    public static final int MAX_TILE_H = 30;
    public static final int PREFERRED_MAP_H = 56;
    public static final int MIN_MAP_H = 32;
    public static final int MAX_MAP_H = 110;
    public static final int MAX_ACTIVITY_ROWS = 3;

    private HomeLayout() {}

    public record Rect(int x, int y, int w, int h) {
        public int right() {
            return x + w;
        }

        public int bottom() {
            return y + h;
        }

        public boolean intersects(Rect o) {
            return x < o.right() && o.x < right() && y < o.bottom() && o.y < bottom();
        }

        public boolean within(int boxW, int boxH) {
            return x >= 0 && y >= 0 && right() <= boxW && bottom() <= boxH;
        }
    }

    /**
     * @param activity     the whole activity block (title and rows), null when no room is left for it
     * @param activityRows rows of the block, 0 to 3
     * @param next         the next-step line under the rank, null when there is no room
     */
    public record Result(Rect map, Rect name, Rect kind, List<Rect> bars, Rect rank, @Nullable Rect next,
                         @Nullable Rect activity, int activityRows, List<Rect> tiles) {
        /** Every rectangle the page draws, for overlap and bounds checks. */
        public List<Rect> all() {
            List<Rect> out = new ArrayList<>(List.of(map, name, kind, rank));
            out.addAll(bars);
            if (next != null) out.add(next);
            if (activity != null) out.add(activity);
            out.addAll(tiles);
            return out;
        }
    }

    private static int blockH(int rows, int rowPitch) {
        return ACTIVITY_TITLE_H + rows * rowPitch + GAP / 2;
    }

    /**
     * @param w         content width
     * @param h         content height (content top to the lowest usable y)
     * @param tiles     number of page tiles (6 without the Players page, 7 with it)
     * @param rowPitch  height of one activity row including its gap
     */

    public static Result compute(int w, int h, int tiles, int rowPitch) {
        int leftW = Math.max(MIN_LEFT, Math.min(Math.round(w * 0.4f), w - MIN_RIGHT));
        leftW = Math.max(1, Math.min(leftW, w));
        // Name, kind, three bars and the rank line.
        int textH = LINE_PITCH * 2 + LINE_PITCH * 3 + LINE_PITCH;
        // Most activity rows that still leave the preferred map; else the most that leave the minimal map; else none.
        int rows = 0;
        for (int min : new int[] {PREFERRED_MAP_H, MIN_MAP_H}) {
            for (int r = MAX_ACTIVITY_ROWS; r >= 1 && rows == 0; r--) {
                if (h - blockH(r, rowPitch) - textH - 3 >= min) rows = r;
            }
        }
        int actH = rows > 0 ? blockH(rows, rowPitch) : 0;
        int avail = h - actH;
        int mapH = avail - textH - 3;
        boolean showNext = mapH - LINE_PITCH >= PREFERRED_MAP_H;
        if (showNext) mapH -= LINE_PITCH;
        mapH = Math.max(MIN_MAP_H, Math.min(MAX_MAP_H, mapH));

        int y = 0;
        Rect map = new Rect(0, y, leftW, mapH);
        y += mapH + 3;
        Rect name = new Rect(0, y, leftW, LINE);
        y += LINE_PITCH;
        Rect kind = new Rect(0, y, leftW, LINE);
        y += LINE_PITCH;
        List<Rect> bars = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            bars.add(new Rect(0, y, leftW, BAR_H));
            y += LINE_PITCH;
        }
        Rect rank = new Rect(0, y, leftW, LINE);
        y += LINE_PITCH;
        Rect next = showNext ? new Rect(0, y, leftW, LINE) : null;

        int rx = leftW + GAP;
        int rw = w - rx;
        int rowCount = (tiles + 1) / 2;
        int gridH = rows > 0 ? h - actH - GAP / 2 : h;
        int tileH = rowCount == 0 ? MIN_TILE_H : (gridH - (rowCount - 1) * TILE_GAP) / rowCount;
        tileH = Math.max(MIN_TILE_H, Math.min(MAX_TILE_H, tileH));
        int colW = (rw - TILE_GAP) / 2;
        List<Rect> grid = new ArrayList<>();
        for (int i = 0; i < tiles; i++) {
            int ty = (i / 2) * (tileH + TILE_GAP);
            boolean last = i == tiles - 1;
            if (last && tiles % 2 == 1) {
                grid.add(new Rect(rx, ty, rw, tileH));
            } else if (i % 2 == 0) {
                grid.add(new Rect(rx, ty, colW, tileH));
            } else {
                grid.add(new Rect(rx + colW + TILE_GAP, ty, rw - colW - TILE_GAP, tileH));
            }
        }
        Rect activity = rows > 0 ? new Rect(0, h - (actH - GAP / 2), w, actH - GAP / 2) : null;
        return new Result(map, name, kind, List.copyOf(bars), rank, next, activity, rows, List.copyOf(grid));
    }
}
