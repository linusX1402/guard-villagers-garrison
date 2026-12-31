package io.github.linusx1402.garrison.client.screen;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The arithmetic of the scribe's desk home page, free of Minecraft classes. Everything is relative to the top left
 * corner of the content box ({@code w} x {@code h}). The left column (about 40 percent) runs over the full height: the
 * map takes the spare height, under it the name and level, then two groups, "Settlement" (chunks and guards bars) and
 * "Your standing" (reputation bar, rank, next step). The right column holds the page tiles (two columns, an odd last
 * tile spans both) with the recent activity directly under them, only as wide as the column.
 * <p>
 * When the box is short, the group headings go first, then the next-step line; the activity block goes only when not
 * even one row fits next to the tiles.
 */
public final class HomeLayout {
    public static final int GAP = 6;
    public static final int TILE_GAP = 2;
    public static final int LINE = 10;
    public static final int LINE_PITCH = 11;
    public static final int BAR_H = 9;
    /** Air between two bars (and between a bar and the line under it). */
    public static final int BAR_GAP = LINE_PITCH - BAR_H;
    public static final int ACTIVITY_TITLE_H = 12;
    public static final int MIN_LEFT = 112;
    public static final int MIN_RIGHT = 142;
    public static final int MIN_TILE_H = 22;
    public static final int PREFERRED_TILE_H = 30;
    public static final int MAX_TILE_H = 34;
    public static final int PREFERRED_MAP_H = 56;
    public static final int MIN_MAP_H = 32;
    /** The map is at most this much taller than wide (a third); it is also capped by this absolute height. */
    public static final int MAX_MAP_H = 220;
    public static final int MAX_ACTIVITY_ROWS = 8;
    /** Space between the map and the name, and between the grid and the activity block. */
    private static final int SMALL = 3;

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
     * @param settlementHead heading of the first group, null when the box is too short for headings
     * @param standingHead   heading of the second group, null likewise
     * @param next           the next-step line under the rank, null when there is no room
     * @param activity       the whole activity block (title and rows), null when no room is left for it
     * @param activityRows   rows that show an entry (0 when the block shows its empty sentence or is missing)
     */
    public record Result(Rect map, Rect name, Rect kind, @Nullable Rect settlementHead, List<Rect> bars,
                         @Nullable Rect standingHead, Rect rank, @Nullable Rect next, @Nullable Rect activity,
                         int activityRows, List<Rect> tiles) {
        /** Every rectangle the page draws, for overlap and bounds checks. */
        public List<Rect> all() {
            List<Rect> out = new ArrayList<>(List.of(map, name, kind, rank));
            out.addAll(bars);
            if (settlementHead != null) out.add(settlementHead);
            if (standingHead != null) out.add(standingHead);
            if (next != null) out.add(next);
            if (activity != null) out.add(activity);
            out.addAll(tiles);
            return out;
        }
    }

    /** Height of the left column's text part for a tier: 0 everything, 1 without headings, 2 also without next step. */
    private static int textH(int tier) {
        int head = tier == 0 ? LINE_PITCH : 0;
        int next = tier <= 1 ? LINE_PITCH : 0;
        int settlement = head + 2 * LINE_PITCH;
        int standing = head + 2 * LINE_PITCH + next;
        return SMALL + LINE_PITCH * 2 + (GAP - 1) + settlement + (GAP - BAR_GAP) + standing;
    }

    private static int blockH(int slots, int rowPitch) {
        return ACTIVITY_TITLE_H + slots * rowPitch;
    }

    /**
     * @param w         content width
     * @param h         content height (content top to the lowest usable y)
     * @param tiles     number of page tiles (6 without the Players page, 7 with it)
     * @param rowPitch  height of one activity row including its gap
     * @param entries   activity entries there are (0 shows the empty sentence in one slot)
     */
    public static Result compute(int w, int h, int tiles, int rowPitch, int entries) {
        int leftW = Math.max(MIN_LEFT, Math.min(Math.round(w * 0.4f), w - MIN_RIGHT));
        leftW = Math.max(1, Math.min(leftW, w));

        // Left column: the richest tier that still leaves a good map, else the last one.
        int tier = 0;
        while (tier < 2 && h - textH(tier) < PREFERRED_MAP_H) tier++;
        int mapH = h - textH(tier);
        mapH = Math.max(1, Math.min(mapH, Math.min(MAX_MAP_H, leftW + leftW / 3)));
        int y = 0;
        Rect map = new Rect(0, y, leftW, mapH);
        y += mapH + SMALL;
        Rect name = new Rect(0, y, leftW, LINE);
        y += LINE_PITCH;
        Rect kind = new Rect(0, y, leftW, LINE);
        y += LINE_PITCH + GAP - 1;
        Rect settlementHead = null;
        if (tier == 0) {
            settlementHead = new Rect(0, y, leftW, LINE);
            y += LINE_PITCH;
        }
        List<Rect> bars = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            bars.add(new Rect(0, y, leftW, BAR_H));
            y += LINE_PITCH;
        }
        y += GAP - BAR_GAP;
        Rect standingHead = null;
        if (tier == 0) {
            standingHead = new Rect(0, y, leftW, LINE);
            y += LINE_PITCH;
        }
        bars.add(new Rect(0, y, leftW, BAR_H));
        y += LINE_PITCH;
        Rect rank = new Rect(0, y, leftW, LINE);
        y += LINE_PITCH;
        Rect next = tier <= 1 ? new Rect(0, y, leftW, LINE) : null;

        // Right column: tiles at their preferred height (else the least), the most activity slots that still fit, then tiles grow.
        int rx = leftW + GAP;
        int rw = w - rx;
        int rowCount = (tiles + 1) / 2;
        int wanted = Math.min(Math.max(entries, 1), MAX_ACTIVITY_ROWS);
        int slots = 0;
        for (int t : new int[] {PREFERRED_TILE_H, MIN_TILE_H}) {
            int gridMin = rowCount * t + (rowCount - 1) * TILE_GAP;
            slots = Math.min(wanted, (h - gridMin - SMALL - ACTIVITY_TITLE_H) / rowPitch);
            if (slots >= 1) break;
        }
        int actH = slots >= 1 ? blockH(slots, rowPitch) : 0;
        int gridH = h - (slots >= 1 ? actH + SMALL : 0);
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
        Rect activity = null;
        if (slots >= 1) {
            int gridBottom = rowCount * tileH + (rowCount - 1) * TILE_GAP;
            activity = new Rect(rx, gridBottom + SMALL, rw, actH);
        }
        int shown = entries <= 0 ? 0 : slots;
        return new Result(map, name, kind, settlementHead, List.copyOf(bars), standingHead, rank, next, activity,
                Math.max(0, shown), List.copyOf(grid));
    }
}
