package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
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
    public static final int HIGHLIGHT = 0xFFFFFFFF;
    public static final int HIGHLIGHT_FILL = 0x50FFFFFF;

    /** Shapes farther than this from the player are not drawn. */
    public static final double DRAW_DISTANCE = 96;

    private PreviewBuilder() {}

    public static int segments(int radius) {
        return Math.clamp(radius * 4L, 24, 96);
    }

    public static void area(Scene scene, Area area, int line, int fill) {
        switch (area) {
            case RectArea r -> scene.box(r.minX(), r.minY(), r.minZ(), r.maxX() + 1.0, r.maxY() + 1.0, r.maxZ() + 1.0, line, fill);
            case CircleArea c -> scene.cylinder(c.centerX() + 0.5, c.centerZ() + 0.5, c.radius() + 0.5,
                    c.minY(), c.maxY() + 1.0, segments(c.radius()), line, fill);
        }
    }

    /** A post: a slim pillar two blocks tall on the spot. */
    public static void post(Scene scene, BlockPos pos, int line, int fill) {
        scene.box(pos.getX() + 0.3, pos.getY(), pos.getZ() + 0.3, pos.getX() + 0.7, pos.getY() + 2.0, pos.getZ() + 0.7, line, fill);
    }

    /** One block outline, used for the first corner, the circle centre and patrol points. */
    public static void marker(Scene scene, int x, int y, int z, int line, int fill) {
        scene.box(x, y, z, x + 1.0, y + 1.0, z + 1.0, line, fill);
    }

    /** Patrol points joined in order; a chevron on every leg shows the direction. */
    public static void patrol(Scene scene, List<BlockPos> route, int line, int fill, double px, double py, double pz) {
        for (int i = 0; i < route.size(); i++) {
            BlockPos p = route.get(i);
            if (!near(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, px, py, pz)) continue;
            double inset = i == 0 ? 0.15 : 0.3;
            scene.box(p.getX() + inset, p.getY(), p.getZ() + inset, p.getX() + 1 - inset, p.getY() + (i == 0 ? 0.9 : 0.5), p.getZ() + 1 - inset, line, fill);
            if (i + 1 < route.size()) {
                BlockPos q = route.get(i + 1);
                double ax = p.getX() + 0.5, ay = p.getY() + 0.15, az = p.getZ() + 0.5;
                double bx = q.getX() + 0.5, by = q.getY() + 0.15, bz = q.getZ() + 0.5;
                scene.line(ax, ay, az, bx, by, bz, line);
                chevron(scene, ax, ay, az, bx, by, bz, line);
            }
        }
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

    /** Everything stored in a territory, in one colour pair. */
    public static void territory(Scene scene, Territory territory, int line, int fill, double px, double py, double pz) {
        for (AreaEntry entry : territory.areas()) {
            if (entry.area().distance((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz)) <= DRAW_DISTANCE) {
                area(scene, entry.area(), line, fill);
            }
        }
        for (Post post : territory.posts()) {
            BlockPos p = post.pos();
            if (near(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, px, py, pz)) post(scene, p, line, fill);
        }
        for (var route : territory.routes()) patrol(scene, route.points(), line, fill, px, py, pz);
    }

    private static boolean near(double x, double y, double z, double px, double py, double pz) {
        double dx = x - px;
        double dy = y - py;
        double dz = z - pz;
        return dx * dx + dy * dy + dz * dz <= DRAW_DISTANCE * DRAW_DISTANCE;
    }
}
