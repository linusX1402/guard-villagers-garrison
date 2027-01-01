package io.github.linusx1402.garrison.client.screen;

/**
 * Centres a small item icon on a line of text by their visible pixels, not by their boxes.
 * Measured from the 26.4.1 assets: the emerald texture has opaque pixels in rows 2..13 of its 16 (12 rows, centre 8.0);
 * the digits of the default font fill rows 0..6 of the 9 px line (7 rows, centre 3.5, font ascent 7 on a 8 px cell).
 * Drawn at 12 px (scale 0.75) the emerald's visible centre sits 6.0 px below the icon's top, so the icon's top
 * goes 2.5 px above the line's top.
 */
final class IconLine {
    static final int LINE_H = 9;
    static final int GLYPH_TOP = 0;
    static final int GLYPH_H = 7;
    static final int TEX_SIZE = 16;
    static final int EMERALD_TOP = 2;
    static final int EMERALD_H = 12;

    private IconLine() {}

    /** Distance from the icon box's top to the centre of the emerald's visible pixels, at the given box size. */
    static float emeraldCentre(int box) {
        return box * (EMERALD_TOP + EMERALD_H / 2.0F) / TEX_SIZE;
    }

    /** The y (may be fractional) of the icon box's top so the emerald's visible pixels centre on the digits of a line starting at lineTop. */
    static float emeraldTop(int lineTop, int box) {
        return lineTop + GLYPH_TOP + GLYPH_H / 2.0F - emeraldCentre(box);
    }
}
