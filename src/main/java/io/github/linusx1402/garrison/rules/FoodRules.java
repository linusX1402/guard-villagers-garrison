package io.github.linusx1402.garrison.rules;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Decisions of a guard filling its store from a villager: food from a farmer or fisherman, tipped arrows from a
 * fletcher. Free of Minecraft types.
 */
public final class FoodRules {
    /** How far a guard looks for a villager, in blocks. */
    public static final double RANGE = 24.0;
    /** One in-game day between two gifts of the same kind to the same guard, in ticks. */
    public static final long COOLDOWN_TICKS = 24000L;
    /** Items handed over per food visit. */
    public static final int COUNT = 3;
    /** The guard stands this close (horizontal) to the villager before it gets the gift. */
    public static final double REACH = 2.0;
    /** The profession id path of the villager that gives tipped arrows. */
    public static final String ARROW_SUPPLIER = "fletcher";

    public enum Food { BREAD, COOKED_COD, COOKED_SALMON }

    /** A villager the guard may walk to: its profession id path, the squared distance, and whether it stands in the guard's zone. */
    public record Candidate(String profession, double distanceSq, boolean inZone) {}

    private FoodRules() {}

    /** True when the store has room for the gift and holds no food yet. The cooldown is checked with {@link #ready}. */
    public static boolean needsFood(boolean storeHasFood, boolean storeHasRoom) {
        return !storeHasFood && storeHasRoom;
    }

    /**
     * True for a ranged guard (bow or crossbow in the main hand) whose store has room and holds no tipped arrows, when
     * the config allows any arrows at all.
     */
    public static boolean needsArrows(boolean rangedWeapon, int arrowsPerDay, boolean storeHasArrows, boolean storeHasRoom) {
        return rangedWeapon && arrowsPerDay > 0 && !storeHasArrows && storeHasRoom;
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

    /** True when this profession gives tipped arrows. */
    public static boolean givesArrows(String profession) {
        return ARROW_SUPPLIER.equals(profession);
    }

    /** How many of a rolled stack of {@code stackCount} arrows may still be given, when {@code remaining} may go out. */
    public static int arrowsToGive(int stackCount, int remaining) {
        return Math.max(0, Math.min(stackCount, remaining));
    }

    /** Index of the nearest candidate that is in range, in the zone and gives food; -1 when there is none. */
    public static int pick(List<Candidate> candidates, double range) {
        return pick(candidates, range, true, false);
    }

    /**
     * Index of the nearest candidate that is in range, in the zone and gives something the guard needs ({@code wantFood}:
     * farmer and fisherman, {@code wantArrows}: fletcher); -1 when there is none.
     */
    public static int pick(List<Candidate> candidates, double range, boolean wantFood, boolean wantArrows) {
        int best = -1;
        double bestDistance = range * range;
        for (int i = 0; i < candidates.size(); i++) {
            Candidate c = candidates.get(i);
            if (!c.inZone()) continue;
            boolean supplies = (wantFood && foodFor(c.profession(), false) != null) || (wantArrows && givesArrows(c.profession()));
            if (!supplies) continue;
            if (c.distanceSq() <= bestDistance) {
                bestDistance = c.distanceSq();
                best = i;
            }
        }
        return best;
    }
}
