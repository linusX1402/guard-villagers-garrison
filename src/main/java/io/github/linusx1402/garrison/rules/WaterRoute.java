package io.github.linusx1402.garrison.rules;

import java.util.function.IntPredicate;

/**
 * When a walked path counts as a swim. Why: roaming trips (strolls, claim trips) should not lead through water;
 * a couple of wet nodes (a ford, a one-block ditch) still pass.
 */
public final class WaterRoute {
    /** Wet nodes a roaming path may have. */
    public static final int MAX_WET_NODES = 2;

    private WaterRoute() {}

    /** True when more than {@code max} of the {@code nodes} path nodes are wet. */
    public static boolean tooWet(int nodes, IntPredicate wetAt, int max) {
        int wet = 0;
        for (int i = 0; i < nodes; i++) {
            if (wetAt.test(i) && ++wet > max) return true;
        }
        return false;
    }
}
