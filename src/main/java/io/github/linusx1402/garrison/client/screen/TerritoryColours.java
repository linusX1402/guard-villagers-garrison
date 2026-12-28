package io.github.linusx1402.garrison.client.screen;

/**
 * A distinct colour per territory from a fixed, map-friendly palette. Shared by the list swatches and (M4) the map
 * overlays. The colour follows the territory's position in the settlement's list, so the first 14 territories of a
 * settlement never share a colour; a later one repeats the palette.
 */
public final class TerritoryColours {
    /** Opaque ARGB, ordered so that neighbours differ clearly: red, blue, yellow, green, purple, orange, cyan, pink, ... */
    private static final int[] PALETTE = {
        0xFFD0453B, // red
        0xFF3F7FD1, // blue
        0xFFE3C13A, // yellow
        0xFF3E9B4F, // green
        0xFF8E5BC2, // purple
        0xFFE08A2C, // orange
        0xFF35B8C4, // cyan
        0xFFE07BA8, // pink
        0xFF8B5E3C, // brown
        0xFF9BC53D, // lime
        0xFF5A4FC9, // indigo
        0xFF7F8C8D, // grey
        0xFFC24FB0, // magenta
        0xFF1F7A6E  // teal
    };
    /** The camp's own colour (palette blue), shared by the Personal Guards map and the Garrison Orders scroll. */
    public static final int CAMP = 0xFF3F7FD1;
    /** The camp's index in the palette, so the map paints it with {@link #CAMP}. */
    public static final int CAMP_INDEX = 1;
    /** Blocks that keep a horse from a duty (the ride-blocker highlight). */
    public static final int BLOCKED_FOR_RIDERS = 0xFFE03030;
    /** Dark outline drawn around swatches. */
    public static final int OUTLINE = 0xFF2A1D10;

    private TerritoryColours() {}

    /** The colour of the territory at this position in the settlement's territory list (stable order). */
    public static int of(int index) {
        return PALETTE[Math.floorMod(index, PALETTE.length)];
    }

    /** Mixes the colour towards white by {@code amount} (0..1), keeping its alpha. */
    public static int lighten(int argb, float amount) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        r += Math.round((255 - r) * amount);
        g += Math.round((255 - g) * amount);
        b += Math.round((255 - b) * amount);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /** The same colour with the given alpha (0-255), for translucent map areas. */
    public static int withAlpha(int argb, int alpha) {
        return (alpha << 24) | (argb & 0xFFFFFF);
    }
}
