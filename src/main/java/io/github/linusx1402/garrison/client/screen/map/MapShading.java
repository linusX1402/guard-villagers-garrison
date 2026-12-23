package io.github.linusx1402.garrison.client.screen.map;

/** The vanilla map shading rules ({@code MapItem.update}) at one block per pixel, without any Minecraft classes. */
public final class MapShading {
    private MapShading() {}

    /** Mirrors {@code MapColor.Brightness} LOW / NORMAL / HIGH (vanilla multipliers 180 / 220 / 255). */
    public enum Shade { LOW, NORMAL, HIGH }

    /**
     * Land: brighter when the column is higher than its north neighbour, darker when lower, plus vanilla's
     * checkerboard dither so flat ground gets the map's typical texture.
     */
    public static Shade land(int height, int northHeight, int px, int pz) {
        double diff = (height - northHeight) * 4.0 / 5.0 + (((px + pz) & 1) - 0.5) * 0.4;
        if (diff > 0.6) {
            return Shade.HIGH;
        }
        return diff < -0.6 ? Shade.LOW : Shade.NORMAL;
    }

    /** Water: deeper is darker, with the same checkerboard dither. */
    public static Shade water(int waterDepth, int px, int pz) {
        double diff = waterDepth * 0.1 + (((px + pz) & 1) * 0.2);
        if (diff < 0.5) {
            return Shade.HIGH;
        }
        return diff > 0.9 ? Shade.LOW : Shade.NORMAL;
    }
}
