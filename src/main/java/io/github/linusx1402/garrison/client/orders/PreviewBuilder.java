package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Territory;
import java.util.List;
import net.minecraft.core.BlockPos;

/** Turns territories and the pending selection into a {@link Scene}. Pure: no level or window access. */
public final class PreviewBuilder {
    public static final int GREEN = 0xFF4CE05C;
    public static final int GREEN_FILL = 0x284CE05C;
    public static final int DIM = 0x8C58A86A;
    public static final int DIM_FILL = 0x0E58A86A;
    public static final int YELLOW = 0xFFF5D73A;
    public static final int YELLOW_FILL = 0x38F5D73A;
    public static final int RED = 0xFFFF4545;
    public static final int RED_FILL = 0x40FF4545;
    public static final int BLUE = 0xFF58A6FF;
    public static final int BLUE_FILL = 0x4058A6FF;
    public static final int BRIGHT = 0xFFB8FFC2;
    public static final int BRIGHT_FILL = 0x30B8FFC2;
    public static final int HIGHLIGHT = 0xFFFFFFFF;
    public static final int HIGHLIGHT_FILL = 0x50FFFFFF;
    /** M4-S3: the camp's own colour, so it never looks like a territory. */
    public static final int CAMP = io.github.linusx1402.garrison.client.screen.TerritoryColours.CAMP;
    public static final int CAMP_FILL = io.github.linusx1402.garrison.client.screen.TerritoryColours.withAlpha(CAMP, 0x28);
    /** The edge of what a camp or settlement may reach: red-orange, so it never looks like the camp's own area. */
    public static final int LIMIT = 0xFFFF5A3C;

    /** Shapes farther than this from the player are not drawn. */
    public static final double DRAW_DISTANCE = 96;

    /** Boxes are drawn a hair larger than the blocks so their lines do not fight the block faces. */
    private static final double GROW = 0.002;

    private PreviewBuilder() {}

    /** The shape's footprint, block aligned, at its lowest and highest level: a box for a rectangle, a staircase ring for a circle. */
    public static void outline(Scene scene, Area area, int line) {
        switch (area) {
            case RectArea r -> scene.box(r.minX(), r.minY(), r.minZ(), r.maxX() + 1.0, r.maxY() + 1.0, r.maxZ() + 1.0, line, 0);
            case CircleArea c -> {
                var footprint = CellOutline.circleFootprint(c.centerX(), c.centerZ(), c.radius());
                CellOutline.ring(footprint, scene, line, c.minY());
                CellOutline.ring(footprint, scene, line, c.maxY() + 1.0);
            }
        }
    }

    /** A post: the two air blocks it stands in. */
    public static void post(Scene scene, BlockPos pos, int line, int fill) {
        blocks(scene, pos, 2, line, fill);
    }

    /** A patrol point: the one air block it stands in. */
    public static void point(Scene scene, BlockPos pos, int line, int fill) {
        blocks(scene, pos, 1, line, fill);
    }

    private static void blocks(Scene scene, BlockPos pos, int height, int line, int fill) {
        scene.box(pos.getX() - GROW, pos.getY() - GROW, pos.getZ() - GROW,
                pos.getX() + 1 + GROW, pos.getY() + height + GROW, pos.getZ() + 1 + GROW, line, fill);
    }

    /** One block outline, used for the first corner and the circle centre. */
    public static void marker(Scene scene, int x, int y, int z, int line, int fill) {
        scene.box(x, y, z, x + 1.0, y + 1.0, z + 1.0, line, fill);
    }

    /**
     * M4-S3: the camp centre, a thin pillar three blocks high standing on the centre block, and a dim ring at its feet
     * that shows how far the camp may reach ({@code maxRadius}).
     */
    public static void campCentre(Scene scene, BlockPos centre, int maxRadius, double px, double py, double pz) {
        double x = centre.getX(), y = centre.getY(), z = centre.getZ();
        scene.box(x + 0.35, y, z + 0.35, x + 0.65, y + 3, z + 0.65, CAMP, CAMP_FILL);
        if (maxRadius > 0) {
            // Follows the terrain (RingGround); where the ground is unknown it stands at the higher of centre and player feet.
            limitRing(scene, centre.getX(), centre.getZ(), maxRadius, RingGround.INSTANCE, Math.max(y, py), LIMIT, px, pz);
        }
    }

    /** How strong the home of a guard is drawn while its duty takes it elsewhere. */
    public static final double SPARE = 0.4;

    /**
     * The home of the selected guard: its block with a thin pillar, and the circle it roams in ({@code radius} 0 = none).
     * {@code spare} (only used when off duty) draws all of it dimmer.
     */
    public static void home(Scene scene, BlockPos pos, int radius, boolean spare) {
        int line = spare ? dim(BLUE, SPARE) : BLUE;
        int fill = spare ? dim(BLUE_FILL, SPARE) : BLUE_FILL;
        double x = pos.getX(), y = pos.getY(), z = pos.getZ();
        point(scene, pos, line, fill);
        scene.box(x + 0.4, y + 1, z + 0.4, x + 0.6, y + 3, z + 0.6, line, fill);
        if (radius > 0) CellOutline.ring(CellOutline.circleFootprint(pos.getX(), pos.getZ(), radius), scene, line, y + 0.05);
    }

    /** Height of the fence above its base line. */
    static final double FENCE_HEIGHT = 2;
    /** Base line lift over the block faces. */
    static final double FENCE_LIFT = 0.05;

    /** Ground level (the Y a player stands at) of a block column; NaN when unknown (unloaded). */
    @FunctionalInterface
    public interface Ground {
        double at(int x, int z);
    }

    /** {@link #limitRing(Scene, int, int, int, Ground, double, int, double, double)} on flat ground at {@code y}. */
    public static void limitRing(Scene scene, int cx, int cz, int radius, double y, int argb, double px, double pz) {
        limitRing(scene, cx, cz, radius, (x, z) -> y, y, argb, px, pz);
    }

    /**
     * The outer boundary of the block columns with {@code dx^2 + dz^2 <= radius^2} around (cx, cz): exactly the rule the
     * camp and settlement checks use ({@link CellOutline#insideDisc}). Drawn as a light fence (a line on the ground, one
     * {@link #FENCE_HEIGHT} higher, ticks every 4 blocks of boundary) so it shows on any terrain. The fence follows
     * {@code ground}: every boundary vertex stands at the highest ground of the ring columns touching it, so
     * neighbouring segments join into one continuous edge; unknown ground uses {@code fallback}. Boundary pieces
     * farther than {@link #DRAW_DISTANCE} from the player (px, pz) are skipped. Costs O(radius): rows, not cells.
     */
    public static void limitRing(Scene scene, int cx, int cz, int radius, Ground ground, double fallback, int argb,
                                 double px, double pz) {
        if (radius <= 0) return;
        double[] run = {0};
        for (int dz = -radius; dz <= radius + 1; dz++) {
            // Horizontal edges on the z line between row dz-1 and row dz, and the vertical sides of row dz.
            int a = CellOutline.halfWidth(dz - 1, radius);
            int b = CellOutline.halfWidth(dz, radius);
            int lo = Math.min(a, b);
            int hi = Math.max(a, b);
            int z = cz + dz;
            if (hi >= 0) {
                if (lo < 0) {
                    fence(scene, cx, cz, radius, ground, fallback, cx - hi, z, cx + hi + 1, z, argb, px, pz, run);
                } else if (hi > lo) {
                    fence(scene, cx, cz, radius, ground, fallback, cx + lo + 1, z, cx + hi + 1, z, argb, px, pz, run);
                    fence(scene, cx, cz, radius, ground, fallback, cx - hi, z, cx - lo, z, argb, px, pz, run);
                }
            }
            if (b >= 0 && dz <= radius) {
                fence(scene, cx, cz, radius, ground, fallback, cx - b, z, cx - b, z + 1, argb, px, pz, run);
                fence(scene, cx, cz, radius, ground, fallback, cx + b + 1, z, cx + b + 1, z + 1, argb, px, pz, run);
            }
        }
    }

    /** One straight boundary run, cut into unit pieces so each follows the terrain. */
    private static void fence(Scene scene, int cx, int cz, int radius, Ground ground, double fallback, int x1, int z1, int x2,
                              int z2, int argb, double px, double pz, double[] run) {
        int dx = Integer.compare(x2, x1);
        int dz = Integer.compare(z2, z1);
        for (int x = x1, z = z1; x != x2 || z != z2; x += dx, z += dz) {
            double mx = x + dx / 2.0 - px;
            double mz = z + dz / 2.0 - pz;
            if (mx * mx + mz * mz > DRAW_DISTANCE * DRAW_DISTANCE) continue;
            double h1 = vertex(cx, cz, radius, ground, fallback, x, z) + FENCE_LIFT;
            double h2 = vertex(cx, cz, radius, ground, fallback, x + dx, z + dz) + FENCE_LIFT;
            scene.line(x, h1, z, x + dx, h2, z + dz, argb);
            scene.line(x, h1 + FENCE_HEIGHT, z, x + dx, h2 + FENCE_HEIGHT, z + dz, argb);
            if (++run[0] >= 4) {
                run[0] = 0;
                scene.line(x, h1, z, x, h1 + FENCE_HEIGHT, z, argb);
            }
        }
    }

    /** Ground at a corner: the highest ground of the four columns around it that lie inside the ring. */
    private static double vertex(int cx, int cz, int radius, Ground ground, double fallback, int x, int z) {
        double best = Double.NaN;
        for (int ox = -1; ox <= 0; ox++) {
            for (int oz = -1; oz <= 0; oz++) {
                if (!CellOutline.insideDisc(x + ox - cx, z + oz - cz, radius)) continue;
                double g = ground.at(x + ox, z + oz);
                if (!Double.isNaN(g) && (Double.isNaN(best) || g > best)) best = g;
            }
        }
        return Double.isNaN(best) ? fallback : best;
    }


    /** A colour with its alpha scaled down. */
    public static int dim(int argb, double factor) {
        int a = (int) Math.round((argb >>> 24) * factor);
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /**
     * One route: a box per point, a leg (with a chevron) between neighbours, then the way back to the join point, drawn
     * last. A route without a join closes its loop with a dimmer line from the last point to the first.
     */
    public static void route(Scene scene, PatrolRoute route, int line, int fill, double px, double py, double pz) {
        List<BlockPos> pts = route.points();
        int n = pts.size();
        for (int i = 0; i < n; i++) {
            BlockPos p = pts.get(i);
            if (near(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, px, py, pz)) point(scene, p, line, fill);
            if (i + 1 < n) leg(scene, p, pts.get(i + 1), line);
        }
        if (n < 2) return;
        if (route.join().isPresent()) {
            int j = route.join().get();
            if (j != n - 1) leg(scene, pts.get(n - 1), pts.get(j), line);
            BlockPos at = pts.get(j);
            scene.box(at.getX() + 0.3, at.getY() + 0.3, at.getZ() + 0.3, at.getX() + 0.7, at.getY() + 0.7, at.getZ() + 0.7, BLUE, BLUE_FILL);
        } else if (n >= 3) {
            leg(scene, pts.get(n - 1), pts.get(0), dim(line, 0.45));
        }
    }

    /** Insert preview: the new point's box, a leg from the selected point to it, and one on to the next point when there is one. */
    public static void insertion(Scene scene, BlockPos from, BlockPos spot, @org.jetbrains.annotations.Nullable BlockPos next, int line, int fill) {
        point(scene, spot, line, fill);
        leg(scene, from, spot, line);
        if (next != null) leg(scene, spot, next, line);
    }

    private static void leg(Scene scene, BlockPos p, BlockPos q, int argb) {
        double ax = p.getX() + 0.5, ay = p.getY() + 0.15, az = p.getZ() + 0.5;
        double bx = q.getX() + 0.5, by = q.getY() + 0.15, bz = q.getZ() + 0.5;
        scene.line(ax, ay, az, bx, by, bz, argb);
        chevron(scene, ax, ay, az, bx, by, bz, argb);
    }

    private static void chevron(Scene scene, double ax, double ay, double az, double bx, double by, double bz, int argb) {
        double dx = bx - ax;
        double dz = bz - az;
        double len = Math.hypot(dx, dz);
        if (len < 1.5) return;
        double ux = dx / len;
        double uz = dz / len;
        double mx = ax + dx * 0.55;
        double my = ay + (by - ay) * 0.55;
        double mz = az + dz * 0.55;
        double back = 0.5;
        double side = 0.35;
        scene.line(mx, my, mz, mx - ux * back - uz * side, my, mz - uz * back + ux * side, argb);
        scene.line(mx, my, mz, mx - ux * back + uz * side, my, mz - uz * back - ux * side, argb);
    }

    /** The posts and routes of a territory in one colour pair; areas are drawn from cached cells, see PreviewScenes. */
    public static void postsAndRoutes(Scene scene, Territory territory, int line, int fill, double px, double py, double pz) {
        for (Post post : territory.posts()) {
            BlockPos p = post.pos();
            if (near(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, px, py, pz)) post(scene, p, line, fill);
        }
        for (PatrolRoute route : territory.routes()) route(scene, route, line, fill, px, py, pz);
    }

    private static boolean near(double x, double y, double z, double px, double py, double pz) {
        double dx = x - px;
        double dy = y - py;
        double dz = z - pz;
        return dx * dx + dy * dy + dz * dz <= DRAW_DISTANCE * DRAW_DISTANCE;
    }
}
