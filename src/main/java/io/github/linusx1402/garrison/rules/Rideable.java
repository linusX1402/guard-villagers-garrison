package io.github.linusx1402.garrison.rules;

import java.util.Optional;

/**
 * What a horse can ride: the one shared rule behind the mounted path checker. A node of a one-block path is rideable when a
 * 2 x 2 horse footprint with footing and {@link #HEADROOM} free blocks fits around it. Pure over {@link Grid}, so it runs on
 * synthetic grids in unit tests; {@link LevelRideGrid} adapts a real level. Common code: no client classes.
 */
public final class Rideable {
    /** Free blocks above the feet level a ridden horse needs (rider included). */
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
        return checkDetailed(g, x, y, z).map(Failure::reason);
    }

    /**
     * Like {@link #check} but with the causing cell. The node passes when ANY of the four footprints containing it passes
     * (a path hugging a wall is fine). When all fail, the failure whose reason is latest in the order unloaded, ladder,
     * door, deep water, low ceiling, narrow is reported: the closest the node came to passing.
     */
    public static Optional<Failure> checkDetailed(Grid g, int x, int y, int z) {
        Failure best = null;
        for (int cx = x - 1; cx <= x; cx++) {
            for (int cz = z - 1; cz <= z; cz++) {
                Failure f = footprint(g, cx, y, cz);
                if (f == null) return Optional.empty();
                if (best == null || rank(f.reason()) > rank(best.reason())) best = f;
            }
        }
        return Optional.ofNullable(best);
    }

    /** The failure of one footprint (corner cx, cz covering cx..cx+1, cz..cz+1), or null when it passes. */
    private static Failure footprint(Grid g, int cx, int y, int cz) {
        Failure worst = null;
        for (int dx = 0; dx <= 1; dx++) {
            for (int dz = 0; dz <= 1; dz++) {
                int x = cx + dx;
                int z = cz + dz;
                Failure f = column(g, x, y, z);
                if (f != null && (worst == null || rank(f.reason()) < rank(worst.reason()))) worst = f;
            }
        }
        return worst;
    }

    /** The most important failure in one column of a footprint: floor below, then HEADROOM cells from the feet up. */
    private static Failure column(Grid g, int x, int y, int z) {
        Failure worst = null;
        Reason floorFail = null;
        Kind floor = g.kind(x, y - 1, z);
        switch (floor) {
            case FLOOR -> { }
            case UNLOADED -> floorFail = Reason.UNLOADED;
            case WATER -> floorFail = Reason.DEEP_WATER;
            case LADDER -> floorFail = Reason.LADDER;
            case DOOR -> floorFail = Reason.DOOR;
            default -> floorFail = Reason.NARROW;
        }
        if (floorFail != null) worst = new Failure(floorFail, x, y - 1, z);
        Failure lowerBlock = null;
        for (int layer = 0; layer < HEADROOM; layer++) {
            Reason r = switch (g.kind(x, y + layer, z)) {
                case AIR -> null;
                case UNLOADED -> Reason.UNLOADED;
                case LADDER -> Reason.LADDER;
                case DOOR -> Reason.DOOR;
                // One block of water at the feet is wadeable; deeper makes the horse swim and throw its rider.
                case WATER -> layer == 0 ? null : Reason.DEEP_WATER;
                default -> layer == HEADROOM - 1 ? Reason.LOW_CEILING : Reason.NARROW;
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
