package io.github.linusx1402.garrison.rules;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** Decisions of a guard getting food from a farmer or fisherman, free of Minecraft types. */
public final class FoodRules {
    /** How far a hungry guard looks for a villager, in blocks. */
    public static final double RANGE = 24.0;
    /** One in-game day between two gifts to the same guard, in ticks. */
    public static final long COOLDOWN_TICKS = 24000L;
    /** Items handed over per visit. */
    public static final int COUNT = 3;
    /** The guard stands this close (horizontal) to the villager before it gets the food. */
    public static final double REACH = 2.0;

    public enum Food { BREAD, COOKED_COD, COOKED_SALMON }

    /** A villager the guard may walk to: its profession id path, the squared distance, and whether it stands in the guard's zone. */
    public record Candidate(String profession, double distanceSq, boolean inZone) {}

    private FoodRules() {}

    /**
     * True when the guard has nothing in the slot the base mod's eat goal reads (the off hand) and it is free. Any other
     * item there (a shield, a bow's arrows) stays: the guard is not given food then.
     */
    public static boolean needsFood(boolean offhandEmpty) {
        return offhandEmpty;
    }

    /** True once the cooldown set at {@code readyAt} has passed. */
    public static boolean ready(long now, long readyAt) {
        return now >= readyAt;
    }

    /** The food a villager of this profession (id path, e.g. "farmer") gives; null for every other profession. */
    public static @Nullable Food foodFor(String profession, boolean salmon) {
        return switch (profession) {
            case "farmer" -> Food.BREAD;
            case "fisherman" -> salmon ? Food.COOKED_SALMON : Food.COOKED_COD;
            default -> null;
        };
    }

    /** Index of the nearest candidate that is in range, in the zone and gives food; -1 when there is none. */
    public static int pick(List<Candidate> candidates, double range) {
        int best = -1;
        double bestDistance = range * range;
        for (int i = 0; i < candidates.size(); i++) {
            Candidate c = candidates.get(i);
            if (!c.inZone() || foodFor(c.profession(), false) == null) continue;
            if (c.distanceSq() <= bestDistance) {
                bestDistance = c.distanceSq();
                best = i;
            }
        }
        return best;
    }
}
