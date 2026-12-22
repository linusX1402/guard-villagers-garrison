package io.github.linusx1402.garrison.client.screen;

import java.util.UUID;

/** A stable colour per territory from a fixed, map-friendly palette. Shared by the list swatches and (M4) the map overlays. */
public final class TerritoryColours {
    /** Opaque ARGB: green, blue, red, yellow, purple, orange, cyan, pink. */
    private static final int[] PALETTE = {
        0xFF4CAF50, 0xFF3F7FD1, 0xFFD0453B, 0xFFE3C13A, 0xFF8E5BC2, 0xFFE08A2C, 0xFF35B8C4, 0xFFE07BA8
    };
    /** Dark outline drawn around swatches. */
    public static final int OUTLINE = 0xFF2A1D10;

    private TerritoryColours() {}

    public static int count() {
        return PALETTE.length;
    }

    public static int of(UUID id) {
        long h = id.getMostSignificantBits() * 0x9E3779B97F4A7C15L ^ id.getLeastSignificantBits();
        h ^= h >>> 32;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return PALETTE[(int) Math.floorMod(h, (long) PALETTE.length)];
    }

    /** The same colour with the given alpha (0-255), for translucent map areas. */
    public static int withAlpha(int argb, int alpha) {
        return (alpha << 24) | (argb & 0xFFFFFF);
    }
}
