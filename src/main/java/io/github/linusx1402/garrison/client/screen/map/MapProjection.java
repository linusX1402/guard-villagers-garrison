package io.github.linusx1402.garrison.client.screen.map;

/**
 * Pure world-to-pixel mapping of the territory map: a square of {@code 2 * halfSize} blocks centred on
 * ({@code centreX}, {@code centreZ}), drawn with {@code blocksPerPixel} blocks per texture pixel. North (-Z) is up.
 * No Minecraft classes, so it can be unit tested.
 */
public record MapProjection(int centreX, int centreZ, int halfSize, int blocksPerPixel) {
    public MapProjection {
        if (halfSize <= 0 || blocksPerPixel <= 0 || (2 * halfSize) % blocksPerPixel != 0) {
            throw new IllegalArgumentException("halfSize must be a positive and 2 * halfSize a multiple of blocksPerPixel");
        }
    }

    /** Width and height of the image in pixels. */
    public int size() {
        return 2 * halfSize / blocksPerPixel;
    }

    /** First (north-west) block covered by the image. */
    public int minX() {
        return centreX - halfSize;
    }

    public int minZ() {
        return centreZ - halfSize;
    }

    /** Pixel column of a world x (fractional pixels allowed, for overlays). Centre maps to {@code size() / 2}. */
    public double pixelX(double worldX) {
        return (worldX - minX()) / blocksPerPixel;
    }

    public double pixelZ(double worldZ) {
        return (worldZ - minZ()) / blocksPerPixel;
    }

    /** Whether the block column lies inside the image. */
    public boolean contains(int worldX, int worldZ) {
        return worldX >= minX() && worldX < minX() + 2 * halfSize && worldZ >= minZ() && worldZ < minZ() + 2 * halfSize;
    }

    /** World x of the first block of pixel column {@code px}. */
    public int worldX(int px) {
        return minX() + px * blocksPerPixel;
    }

    public int worldZ(int pz) {
        return minZ() + pz * blocksPerPixel;
    }
}
