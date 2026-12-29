package io.github.linusx1402.garrison.client.screen.map;

import io.github.linusx1402.garrison.land.LandGeometry.Edge;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure mapping from claim border edges to screen pixels, shared by every map that draws the claim outline. No game
 * classes, no drawing. A map gives its view (world origin and span in blocks) and its inner square (screen origin and
 * side in px); the result is whole-pixel, axis-aligned lines, so the border stays crisp at every zoom.
 */
public final class LandOutline {
    private LandOutline() {}

    /** An axis-aligned line in screen px: {@code x0 <= x1}, {@code y0 <= y1}, and one of the two spans is empty. */
    public record Seg(int x0, int y0, int x1, int y1) {
        public boolean horizontal() {
            return y0 == y1;
        }
    }

    /** Screen px of a world coordinate: the same rounding the maps use for markers. */
    public static int pixel(double world, int viewMin, int span, int origin, int side) {
        return origin + (int) Math.round((world - viewMin) / span * side);
    }

    /**
     * One segment per edge. A chunk is 16 blocks: NORTH and SOUTH edges run along x at the chunk's top or bottom z,
     * WEST and EAST edges along z at its left or right x. Edges wholly outside the inner square are dropped.
     */
    public static List<Seg> segments(List<Edge> edges, int viewMinX, int viewMinZ, int span, int ix, int iy, int side) {
        List<Seg> out = new ArrayList<>(edges.size());
        for (Edge e : edges) {
            int bx = e.chunk().x() * 16;
            int bz = e.chunk().z() * 16;
            Seg s = switch (e.side()) {
                case NORTH -> run(bx, bz, bx + 16, bz);
                case SOUTH -> run(bx, bz + 16, bx + 16, bz + 16);
                case WEST -> run(bx, bz, bx, bz + 16);
                case EAST -> run(bx + 16, bz, bx + 16, bz + 16);
            };
            int x0 = pixel(s.x0, viewMinX, span, ix, side);
            int x1 = pixel(s.x1, viewMinX, span, ix, side);
            int y0 = pixel(s.y0, viewMinZ, span, iy, side);
            int y1 = pixel(s.y1, viewMinZ, span, iy, side);
            if (x1 < ix - 1 || x0 > ix + side + 1 || y1 < iy - 1 || y0 > iy + side + 1) continue;
            out.add(new Seg(x0, y0, x1, y1));
        }
        return out;
    }

    /** Dashes of {@code on} px with {@code off} px gaps along a segment; each dash is a one-pixel-thick segment. */
    public static List<Seg> dashes(Seg s, int on, int off) {
        List<Seg> out = new ArrayList<>();
        int step = Math.max(1, on + off);
        if (s.horizontal()) {
            for (int a = s.x0; a <= s.x1; a += step) out.add(new Seg(a, s.y0, Math.min(a + on - 1, s.x1), s.y1));
        } else {
            for (int a = s.y0; a <= s.y1; a += step) out.add(new Seg(s.x0, a, s.x1, Math.min(a + on - 1, s.y1)));
        }
        return out;
    }

    /** Edge to world line, kept as a Seg of block coordinates. */
    private static Seg run(int x0, int z0, int x1, int z1) {
        return new Seg(x0, z0, x1, z1);
    }
}
