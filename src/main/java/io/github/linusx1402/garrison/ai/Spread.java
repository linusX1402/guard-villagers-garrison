package io.github.linusx1402.garrison.ai;

import java.util.List;
import net.minecraft.core.BlockPos;

/** Pure rules for idle settlement guards spreading out: where to walk so that the guards are not clumped. */
public final class Spread {
    /** Another guard of the settlement within this many blocks makes a guard crowded. */
    public static final double CROWD_RADIUS = 16;
    /** A guard with this many close others is crowded. */
    public static final int CROWD_COUNT = 2;
    /** A crowded guard takes a long trip on average once in this many rounds, if that is more often than the setting. */
    public static final int CROWDED_TRIP_CHANCE = 3;
    /** Random columns looked at when a long trip is chosen. */
    public static final int TRIP_CANDIDATES = 5;

    private Spread() {}

    /** Flat distance from {@code pos} to the nearest of {@code others}; infinite without others. */
    public static double nearest(BlockPos pos, List<BlockPos> others) {
        double best = Double.POSITIVE_INFINITY;
        for (BlockPos other : others) {
            best = Math.min(best, flat(pos, other));
        }
        return best;
    }

    /** True when at least {@link #CROWD_COUNT} of {@code others} are within {@link #CROWD_RADIUS} of {@code pos}. */
    public static boolean crowded(BlockPos pos, List<BlockPos> others) {
        int close = 0;
        for (BlockPos other : others) {
            if (flat(pos, other) <= CROWD_RADIUS && ++close >= CROWD_COUNT) return true;
        }
        return false;
    }

    /** The 1-in-N chance of a long trip: the setting, or at most {@link #CROWDED_TRIP_CHANCE} when crowded. */
    public static int tripChance(int configured, boolean crowded) {
        return crowded ? Math.min(configured, CROWDED_TRIP_CHANCE) : configured;
    }

    /** The candidate farthest from the nearest of {@code others}; the first one on ties; null without candidates. */
    public static BlockPos farthest(List<BlockPos> candidates, List<BlockPos> others) {
        BlockPos best = null;
        double bestDistance = -1;
        for (BlockPos candidate : candidates) {
            double distance = nearest(candidate, others);
            if (distance > bestDistance) {
                best = candidate;
                bestDistance = distance;
            }
        }
        return best;
    }

    /** Weight of a stroll spot: a random value in [0, 1), scaled down the closer another guard stands (full beyond the crowd radius). */
    public static double strollWeight(double random, BlockPos spot, List<BlockPos> others) {
        double near = Math.min(nearest(spot, others), CROWD_RADIUS);
        return random * (0.3 + 0.7 * near / CROWD_RADIUS);
    }

    private static double flat(BlockPos a, BlockPos b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }
}
