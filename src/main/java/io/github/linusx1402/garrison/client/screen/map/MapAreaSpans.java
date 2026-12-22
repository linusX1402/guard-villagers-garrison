package io.github.linusx1402.garrison.client.screen.map;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.RectArea;

/**
 * Row spans of an area seen from above, in block columns: the exact set of columns {@link Area#contains} accepts
 * (ignoring height). Pure, so the overlay maths can be unit tested without a client.
 */
public final class MapAreaSpans {
    private MapAreaSpans() {}

    /**
     * The block columns the area covers on the row {@code blockZ}, as {@code {firstX, endX}} (end exclusive), or
     * {@code null} when the row is outside the area.
     */
    public static int[] span(Area area, int blockZ) {
        return switch (area) {
            case RectArea r -> blockZ < r.minZ() || blockZ > r.maxZ() ? null : new int[] {r.minX(), r.maxX() + 1};
            case CircleArea c -> {
                long dz = (long) blockZ - c.centerZ();
                long rest = (long) c.radius() * c.radius() - dz * dz;
                if (rest < 0) yield null;
                int half = (int) Math.floor(Math.sqrt((double) rest));
                // Guard against rounding of the root on large radii.
                while ((long) (half + 1) * (half + 1) <= rest) half++;
                while ((long) half * half > rest) half--;
                yield new int[] {c.centerX() - half, c.centerX() + half + 1};
            }
            default -> null;
        };
    }

    /** Whether the area covers the block column (ignores height). */
    public static boolean covers(Area area, int blockX, int blockZ) {
        int[] s = span(area, blockZ);
        return s != null && blockX >= s[0] && blockX < s[1];
    }
}
