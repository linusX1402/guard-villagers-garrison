package io.github.linusx1402.garrison.client.screen.map;

import java.util.function.IntUnaryOperator;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Draws land borders the same way on every map: a coloured line with a thin dark line inside it, readable on any terrain. */
final class LandBorders {
    private static final int SHADOW = 0x90000000;

    private LandBorders() {}

    /**
     * @param cell   pixels per chunk (decides the thickness)
     * @param px     screen x at which a chunk column starts
     * @param pz     screen y at which a chunk row starts
     * @param x0     the visible part of the map; rectangles outside it are skipped
     */
    static void draw(GuiGraphicsExtractor g, LandOutline outline, int cell, IntUnaryOperator px, IntUnaryOperator pz, int colour,
                     int x0, int y0, int x1, int y1) {
        int t = cell >= 8 ? 2 : 1;
        // All dark lines first, so none lies on top of a neighbouring chunk's coloured line.
        if (cell >= 6) fill(g, outline, px, pz, t + 1, SHADOW, x0, y0, x1, y1);
        fill(g, outline, px, pz, t, colour, x0, y0, x1, y1);
    }

    private static void fill(GuiGraphicsExtractor g, LandOutline outline, IntUnaryOperator px, IntUnaryOperator pz, int t, int colour,
                             int x0, int y0, int x1, int y1) {
        for (LandOutline.Rect r : outline.rects(px, pz, t)) {
            if (r.x1() > x0 && r.x0() < x1 && r.y1() > y0 && r.y0() < y1) g.fill(r.x0(), r.y0(), r.x1(), r.y1(), colour);
        }
    }
}
