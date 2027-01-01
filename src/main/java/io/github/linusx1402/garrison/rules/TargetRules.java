package io.github.linusx1402.garrison.rules;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** Scores enemies and decides when a guard swaps its target. Pure: distances in blocks, times in ticks. */
public final class TargetRules {
    /** A target is kept at least this long before a normal switch. */
    public static final int MIN_HOLD = 40;
    /** A ranged guard switches only to an enemy scoring more than this above the current one. */
    public static final double RANGED_MARGIN = 8;
    /** Ticks between two checks. */
    public static final int RECHECK = 20;
    /** A hit this recent counts fully. */
    public static final int HIT_WINDOW = 60;
    /** A hit this recent still counts, half. */
    public static final int HIT_MEMORY = 100;
    private static final double HIT_BONUS = 20;
    private static final double OLD_HIT_BONUS = 10;
    /** Melee reach plus this is what a melee guard can walk up to at once. */
    private static final double MELEE_SLACK = 2;

    /**
     * One enemy. {@code sinceHitMe} is the ticks since it hurt the guard (large = never). {@code presentDanger}: visible and
     * either hit the guard within {@link #HIT_MEMORY} ticks or within its reach (weapon reach for ranged, reach + 2 for melee).
     */
    public record Cand(int id, double dist, boolean visible, int sinceHitMe, boolean lowPriority, boolean presentDanger) {
        public Cand(int id, double dist, boolean visible, int sinceHitMe) {
            this(id, dist, visible, sinceHitMe, false, false);
        }
    }

    private TargetRules() {}

    public static double score(Cand c) {
        double hit = c.sinceHitMe() <= HIT_WINDOW ? HIT_BONUS : c.sinceHitMe() <= HIT_MEMORY ? OLD_HIT_BONUS : 0;
        return -c.dist() + hit;
    }

    /** Highest score among visible candidates, ties by smaller id. Low priority ones only when no other one is a present danger. */
    public static @Nullable Cand best(List<Cand> cands) {
        boolean danger = dangerBesidesLow(cands);
        Cand best = null;
        for (Cand c : cands) {
            if (!c.visible() || (danger && c.lowPriority())) continue;
            if (best == null || score(c) > score(best) || (score(c) == score(best) && c.id() < best.id())) best = c;
        }
        return best;
    }

    private static boolean dangerBesidesLow(List<Cand> cands) {
        for (Cand c : cands) if (c.visible() && !c.lowPriority() && c.presentDanger()) return true;
        return false;
    }

    /** True when a guard on a vex should leave it for {@code best}. */
    private static boolean leaveLowPriority(@Nullable Cand cur, Cand best) {
        return cur != null && cur.lowPriority() && !best.lowPriority() && best.presentDanger() && best.visible();
    }

    /** {@code cur} null = the current target is dead or gone: switch at once. */
    public static boolean shouldSwitchRanged(int heldTicks, @Nullable Cand cur, @Nullable Cand best) {
        if (best == null) return false;
        if (cur == null || !cur.visible()) return true;
        if (best.id() == cur.id()) return false;
        if (leaveLowPriority(cur, best)) return true;
        if (best.lowPriority() && !cur.lowPriority() && cur.presentDanger()) return false;
        return heldTicks >= MIN_HOLD && score(best) > score(cur) + RANGED_MARGIN;
    }

    /**
     * A melee guard that cannot reach its target fights the enemy that hits it and stands within its reach, at once. Otherwise it
     * pushes against that enemy on its way to the target and only takes the hits.
     */
    public static boolean fightsHitterInReach(boolean targetInReach, boolean targetLowPriority, boolean hitterInReach, Cand hitter) {
        return !targetInReach && hitterInReach && hitter.visible() && hitter.sinceHitMe() <= HIT_WINDOW
                && (targetLowPriority || !hitter.lowPriority());
    }

    /** Melee guards switch rarely: only off a target out of reach (or unseen) onto a close enemy that hit them. */
    public static boolean shouldSwitchMelee(int heldTicks, @Nullable Cand cur, @Nullable Cand best, double reach) {
        if (best == null) return false;
        if (cur == null) return true;
        if (best.id() == cur.id()) return false;
        double near = reach + MELEE_SLACK;
        if (leaveLowPriority(cur, best) && best.dist() <= near) return true;
        if (best.lowPriority() && !cur.lowPriority() && cur.presentDanger()) return false;
        if (heldTicks < MIN_HOLD) return false;
        return (cur.dist() > near || !cur.visible()) && best.sinceHitMe() <= HIT_WINDOW && best.dist() <= near;
    }
}
