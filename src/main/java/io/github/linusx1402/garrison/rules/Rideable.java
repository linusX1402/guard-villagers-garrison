package io.github.linusx1402.garrison.rules;

import java.util.Optional;

/**
 * What a horse can ride: the one shared rule behind the mounted path checker. A node of a one-block path is rideable when a
 * 2 x 2 horse footprint with footing and {@link #HEADROOM} free blocks fits around it. Pure over {@link Grid}, so it runs on
 * synthetic grids in unit tests; {@link LevelRideGrid} adapts a real level. Common code: no client classes.
 */
public final class Rideable {
    /** Free blocks above the feet level a ridden horse needs (rider included); other mounts: {@link MountKind#headroom}. */
    public static final int HEADROOM = 3;
    /** A horse cannot jump higher than this many blocks. */
    public static final int MAX_CLIMB = 1;
    /** A horse will not step down further than this many blocks. */
    public static final int MAX_DROP = 3;

    private Rideable() {}

    /** What stands in one cell, as far as a ridden horse cares. */
    public enum Kind {
        AIR,
        /** A block with a usable top face (see {@link Footing#isFloor}); no fluid. */
        FLOOR,
        /** Collision that is no usable footing. */
        SOLID,
        /** Fence, wall or gate-like collision that is taller than one block. */
        FENCE,
        /** Ladder, vine, scaffolding. */
        LADDER,
        /** Door, trapdoor, fence gate. */
        DOOR,
        WATER,
        UNLOADED
    }

    public interface Grid {
        Kind kind(int x, int y, int z);
    }

    /** Why a spot or a step cannot be ridden. {@link #key()} is the lang and packet key. */
    public enum Reason {
        LADDER, DOOR, NARROW, LOW_CEILING, DEEP_WATER, DROP, CLIMB, UNLOADED, UNREACHABLE;

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** A failing spot: the reason and the cell that causes it (the ladder, the ceiling block, the wall...). */
    public record Failure(Reason reason, int x, int y, int z) {}

    /** Reasons from the one reported first to the one reported last; the reason latest in this list wins between footprints. */
    private static final Reason[] PRIORITY = {
        Reason.UNLOADED, Reason.LADDER, Reason.DOOR, Reason.DEEP_WATER, Reason.LOW_CEILING, Reason.NARROW
    };

    private static int rank(Reason reason) {
        for (int i = 0; i < PRIORITY.length; i++) if (PRIORITY[i] == reason) return i;
        return -1;
    }

    /** Whether a horse can stand with a footprint around the node (feet level {@code y}); empty means yes. */
    public static Optional<Reason> check(Grid g, int x, int y, int z) {
        return check(g, x, y, z, HEADROOM);
    }

    /** {@link #check(Grid, int, int, int)} for a mount that needs {@code headroom} free blocks. */
    public static Optional<Reason> check(Grid g, int x, int y, int z, int headroom) {
        return checkDetailed(g, x, y, z, headroom).map(Failure::reason);
    }

    /**
     * Like {@link #check} but with the causing cell. The node passes when ANY of the four footprints containing it passes
     * (a path hugging a wall is fine). When all fail, the failure whose reason is latest in the order unloaded, ladder,
     * door, deep water, low ceiling, narrow is reported: the closest the node came to passing.
     */
    public static Optional<Failure> checkDetailed(Grid g, int x, int y, int z) {
        return checkDetailed(g, x, y, z, HEADROOM);
    }

    /** {@link #checkDetailed(Grid, int, int, int)} for a mount that needs {@code headroom} free blocks. */
    public static Optional<Failure> checkDetailed(Grid g, int x, int y, int z, int headroom) {
        Failure best = null;
        for (int cx = x - 1; cx <= x; cx++) {
            for (int cz = z - 1; cz <= z; cz++) {
                Failure f = footprint(g, cx, y, cz, headroom);
                if (f == null) return Optional.empty();
                if (best == null || rank(f.reason()) > rank(best.reason())) best = f;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Whether the footprint with corner cx, cz (covering cx..cx+1, cz..cz+1) passes for a horse with feet level y. */
    public static boolean footprintPasses(Grid g, int cx, int y, int cz) {
        return footprintPasses(g, cx, y, cz, HEADROOM);
    }

    public static boolean footprintPasses(Grid g, int cx, int y, int cz, int headroom) {
        return footprint(g, cx, y, cz, headroom) == null;
    }

    private static final int NO_FLOOR = Integer.MIN_VALUE;

    /**
     * The level of the floor block of one column: the node's own floor (y-1), one higher (y) or one lower (y-2, with air at
     * y-1), or {@link #NO_FLOOR}. A slope or a diagonal step has columns at different levels.
     */
    private static int floorLevel(Grid g, int x, int y, int z) {
        if (g.kind(x, y, z) == Kind.FLOOR) return y;
        Kind below = g.kind(x, y - 1, z);
        if (below == Kind.FLOOR) return y - 1;
        if (below == Kind.AIR && g.kind(x, y - 2, z) == Kind.FLOOR) return y - 2;
        return NO_FLOOR;
    }

    private static Reason floorReason(Kind floor) {
        return switch (floor) {
            case UNLOADED -> Reason.UNLOADED;
            case WATER -> Reason.DEEP_WATER;
            case LADDER -> Reason.LADDER;
            case DOOR -> Reason.DOOR;
            default -> Reason.NARROW;
        };
    }

    /**
     * The failure of one footprint (corner cx, cz covering cx..cx+1, cz..cz+1), or null when it passes. Each column may have
     * its floor one block higher or lower than the node, but the columns of a footprint differ by at most one block; the
     * headroom is counted from the highest floor.
     */
    private static Failure footprint(Grid g, int cx, int y, int cz, int headroom) {
        Failure worst = null;
        int[] floors = new int[4];
        int max = NO_FLOOR;
        int min = Integer.MAX_VALUE;
        int maxX = cx;
        int maxZ = cz;
        for (int i = 0; i < 4; i++) {
            int x = cx + (i & 1);
            int z = cz + (i >> 1);
            floors[i] = floorLevel(g, x, y, z);
            if (floors[i] == NO_FLOOR) {
                Failure f = new Failure(floorReason(g.kind(x, y - 1, z)), x, y - 1, z);
                if (worst == null || rank(f.reason()) < rank(worst.reason())) worst = f;
            } else {
                if (floors[i] > max) {
                    max = floors[i];
                    maxX = x;
                    maxZ = z;
                }
                min = Math.min(min, floors[i]);
            }
        }
        if (max != NO_FLOOR && max - min > 1 && worst == null) worst = new Failure(Reason.NARROW, maxX, max, maxZ);
        int base = max == NO_FLOOR ? y : max + 1;
        for (int i = 0; i < 4; i++) {
            Failure f = column(g, cx + (i & 1), base, cz + (i >> 1), headroom);
            if (f != null && (worst == null || rank(f.reason()) < rank(worst.reason()))) worst = f;
        }
        return worst;
    }

    /** The most important failure in the {@code headroom} cells from the feet level {@code y} up in one column. */
    private static Failure column(Grid g, int x, int y, int z, int headroom) {
        Failure worst = null;
        Failure lowerBlock = null;
        for (int layer = 0; layer < headroom; layer++) {
            Reason r = switch (g.kind(x, y + layer, z)) {
                case AIR -> null;
                case UNLOADED -> Reason.UNLOADED;
                case LADDER -> Reason.LADDER;
                case DOOR -> Reason.DOOR;
                // One block of water at the feet is wadeable; deeper makes the horse swim and throw its rider.
                case WATER -> layer == 0 ? null : Reason.DEEP_WATER;
                // From the third cell up it is the rider that does not fit.
                default -> layer >= HEADROOM - 1 ? Reason.LOW_CEILING : Reason.NARROW;
            };
            if (r == Reason.NARROW && lowerBlock == null) lowerBlock = new Failure(r, x, y + layer, z);
            if (r != null && (worst == null || rank(r) < rank(worst.reason()))) worst = new Failure(r, x, y + layer, z);
        }
        // A wall that reaches the ceiling layer is a wall, not a low ceiling.
        if (worst != null && worst.reason() == Reason.LOW_CEILING && lowerBlock != null) return lowerBlock;
        return worst;
    }

    /** Whether a step of {@code dy} blocks between two path nodes: DROP below -3, CLIMB above +1. */
    public static Optional<Reason> step(int dy) {
        if (dy < -MAX_DROP) return Optional.of(Reason.DROP);
        if (dy > MAX_CLIMB) return Optional.of(Reason.CLIMB);
        return Optional.empty();
    }
}
