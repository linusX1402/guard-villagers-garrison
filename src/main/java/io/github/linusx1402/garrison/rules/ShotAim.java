package io.github.linusx1402.garrison.rules;

/**
 * Aim for guards shooting arrows and bolts: the effective crossbow range, and the direction that makes a projectile
 * hit a moving target, with drop and drag taken into account. Pure maths, no Minecraft types.
 */
public final class ShotAim {
    /** Vanilla arrow physics per tick: the position moves, then the speed is scaled, then gravity applies. */
    private static final double DRAG = 0.99;
    private static final double GRAVITY = 0.05;
    private static final int MAX_TICKS = 120;
    /** Never lead a target by more than this many blocks, so a stuttering target cannot make a shot wild. */
    public static final double MAX_LEAD = 6.0;
    private static final double MAX_PITCH = 1.2;
    private static final double MIN_PITCH = -1.0;

    private ShotAim() {
    }

    /** Result: a direction (not normalised) and whether the solver found a solution. */
    public record Aim(double x, double y, double z, boolean solved) {
    }

    /** The crossbow range in blocks: a player who raised the base mod's value keeps it. */
    public static double effectiveCrossbowRange(double baseModRadius, double garrisonRange) {
        return Math.max(baseModRadius, garrisonRange);
    }

    /**
     * Ticks a projectile needs to cover {@code distance} blocks horizontally when it leaves flat at {@code speed}.
     * Returns {@code MAX_TICKS} if drag stops it first.
     */
    public static double flightTicks(double distance, double speed) {
        if (distance <= 0 || speed <= 0) return 0;
        double ratio = distance * (1 - DRAG) / speed;
        if (ratio >= 1) return MAX_TICKS;
        return Math.min(MAX_TICKS, Math.log(1 - ratio) / Math.log(DRAG));
    }

    /** Height of the projectile when it has covered {@code distance} horizontally, or NaN if it never gets there. */
    static double heightAt(double pitch, double distance, double speed) {
        double hv = speed * Math.cos(pitch);
        double vv = speed * Math.sin(pitch);
        double h = 0;
        double y = 0;
        for (int i = 0; i < MAX_TICKS; i++) {
            double nh = h + hv;
            double ny = y + vv;
            if (nh >= distance) {
                double f = hv <= 0 ? 0 : (distance - h) / hv;
                return y + (ny - y) * f;
            }
            h = nh;
            y = ny;
            hv *= DRAG;
            vv = vv * DRAG - GRAVITY;
        }
        return Double.NaN;
    }

    /** The launch pitch (radians) that hits a point {@code dy} higher at horizontal {@code distance}, or NaN. */
    public static double solvePitch(double distance, double dy, double speed) {
        double lo = MIN_PITCH;
        double hi = MAX_PITCH;
        double top = heightAt(hi, distance, speed);
        if (Double.isNaN(top) || top < dy) return Double.NaN;
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            double h = heightAt(mid, distance, speed);
            if (Double.isNaN(h) || h < dy) lo = mid;
            else hi = mid;
        }
        return (lo + hi) / 2;
    }

    /**
     * Direction to shoot at a target.
     *
     * @param dx,dy,dz   from the projectile's start to the point to hit (use the target's lower body for dy)
     * @param tvx,tvz    the target's horizontal movement in blocks per tick
     * @param speed      launch speed in blocks per tick
     * @param yawOffset  rotation around the vertical axis in radians (multishot spread), 0 for a single shot
     */
    public static Aim solve(double dx, double dy, double dz, double tvx, double tvz, double speed, double yawOffset) {
        double px = dx;
        double pz = dz;
        for (int i = 0; i < 3; i++) {
            double t = flightTicks(Math.hypot(px, pz), speed);
            px = dx + tvx * t;
            pz = dz + tvz * t;
        }
        double lx = px - dx;
        double lz = pz - dz;
        double lead = Math.hypot(lx, lz);
        if (lead > MAX_LEAD) {
            px = dx + lx / lead * MAX_LEAD;
            pz = dz + lz / lead * MAX_LEAD;
        }
        double distance = Math.hypot(px, pz);
        double pitch = solvePitch(distance, dy, speed);
        if (Double.isNaN(pitch) || distance < 1.0e-4) return new Aim(dx, dy, dz, false);
        double yaw = Math.atan2(pz, px) + yawOffset;
        return new Aim(Math.cos(pitch) * Math.cos(yaw), Math.sin(pitch), Math.cos(pitch) * Math.sin(yaw), true);
    }
}
