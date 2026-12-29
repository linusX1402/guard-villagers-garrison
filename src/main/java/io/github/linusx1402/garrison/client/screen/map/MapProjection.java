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

    /** Half the side of the largest vanilla map (2048 blocks): the least a map is bounded to. */
    public static final int DEFAULT_HALF = 1024;

    /**
     * The bounds of a map: 2048 x 2048 blocks around the centre, grown (to whole chunks) when something lies farther
     * than {@code reach} blocks away on either axis, so everything that belongs on the map fits.
     */
    public static MapProjection bounded(int centreX, int centreZ, int reach) {
        int half = Math.max(DEFAULT_HALF, (Math.max(0, reach) + 16 + 15) / 16 * 16);
        return new MapProjection(centreX, centreZ, half, 1);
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

    /**
     * The square part of the image that is shown: {@code span} blocks across from block ({@code minX}, {@code minZ}).
     * The widget draws the matching region of the texture over its whole inner square.
     */
    public record View(int minX, int minZ, int span) {
        /** Fraction 0..1 across the view of a world x (fractional blocks allowed). */
        public double fractionX(double worldX) {
            return (worldX - minX) / span;
        }

        public double fractionZ(double worldZ) {
            return (worldZ - minZ) / span;
        }

        /** The world block under a fraction across the view. */
        public int blockX(double fraction) {
            return (int) Math.floor(minX + fraction * span);
        }

        public int blockZ(double fraction) {
            return (int) Math.floor(minZ + fraction * span);
        }
    }

    /** The whole image as the view. */
    public View fullView() {
        return new View(minX(), minZ(), 2 * halfSize);
    }

    /**
     * The view for a box of blocks ({@code boxMaxX}/{@code boxMaxZ} exclusive): the box grown by {@code margin} on
     * every side, made square and at least {@code minSpan} wide, centred on the box and moved back inside the image
     * when it sticks out. Never wider than the image. The span is a multiple of {@code blocksPerPixel}.
     */
    public View view(int boxMinX, int boxMinZ, int boxMaxX, int boxMaxZ, int margin, int minSpan) {
        int full = 2 * halfSize;
        int x0 = boxMinX - margin;
        int x1 = boxMaxX + margin;
        int z0 = boxMinZ - margin;
        int z1 = boxMaxZ + margin;
        int span = Math.max(Math.max(x1 - x0, z1 - z0), minSpan);
        span = Math.min(full, ((span + blocksPerPixel - 1) / blocksPerPixel) * blocksPerPixel);
        int vx = Math.floorDiv(x0 + x1 - span, 2);
        int vz = Math.floorDiv(z0 + z1 - span, 2);
        vx = Math.max(minX(), Math.min(vx, minX() + full - span));
        vz = Math.max(minZ(), Math.min(vz, minZ() + full - span));
        return new View(vx, vz, span);
    }

    /**
     * The view scaled by {@code factor} (below 1 zooms in) around the world point ({@code anchorX}, {@code anchorZ}),
     * which stays at the same place on the map. The span is kept between {@code minSpan} and the whole image, is a
     * multiple of {@code blocksPerPixel}, and the view is moved back inside the image.
     */
    public View zoom(View v, double factor, double anchorX, double anchorZ, int minSpan) {
        int full = 2 * halfSize;
        int span = (int) Math.round(v.span() * factor);
        span = Math.max(Math.min(minSpan, full), Math.min(full, span));
        span = Math.max(blocksPerPixel, (span / blocksPerPixel) * blocksPerPixel);
        double fx = v.fractionX(anchorX);
        double fz = v.fractionZ(anchorZ);
        return clamp((int) Math.round(anchorX - fx * span), (int) Math.round(anchorZ - fz * span), span);
    }

    /** The view moved by whole blocks, kept inside the image. */
    public View pan(View v, int dx, int dz) {
        return clamp(v.minX() + dx, v.minZ() + dz, v.span());
    }

    private View clamp(int vx, int vz, int span) {
        int full = 2 * halfSize;
        span = Math.min(full, span);
        vx = Math.max(minX(), Math.min(vx, minX() + full - span));
        vz = Math.max(minZ(), Math.min(vz, minZ() + full - span));
        return new View(vx, vz, span);
    }

    /** The view for a {@link Box} of blocks (both corners inclusive). */
    public View view(Box box, int margin, int minSpan) {
        return view(box.minX, box.minZ, box.maxX + 1, box.maxZ + 1, margin, minSpan);
    }

    /** The bounding box of the blocks fed to {@link #include}; both corners inclusive. */
    public static final class Box {
        private int minX = Integer.MAX_VALUE;
        private int minZ = Integer.MAX_VALUE;
        private int maxX = Integer.MIN_VALUE;
        private int maxZ = Integer.MIN_VALUE;

        public boolean isEmpty() {
            return minX > maxX;
        }

        /** The largest distance of the box from a point along either axis (0 for an empty box). */
        public int reachFrom(int x, int z) {
            if (isEmpty()) return 0;
            return Math.max(Math.max(Math.abs(minX - x), Math.abs(maxX - x)), Math.max(Math.abs(minZ - z), Math.abs(maxZ - z)));
        }

        public void include(int x, int z) {
            minX = Math.min(minX, x);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxZ = Math.max(maxZ, z);
        }
    }
}
