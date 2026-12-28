package io.github.linusx1402.garrison.rules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * When a hurt guard falls back, rests, gives up or turns on an enemy that corners it, and which refuge it tries first.
 * Pure logic, no Minecraft types, so it can be unit tested. Times are game ticks, health is in percent of the maximum.
 */
public final class RetreatRules {
    /** A fight counts for this many ticks after the last hit by a living attacker. */
    public static final int RECENT_TICKS = 100;
    /** Resting without any gain in health for this long ends the retreat (no food, no regeneration). */
    public static final int STALL_TICKS = 1200;
    /** Threats this close, or whose target is the guard, count. */
    public static final double THREAT_RADIUS = 16;
    /** Distance of a threat that can hit the guard. */
    public static final double CORNER_REACH = 3;
    public static final int CORNER_FAILURES = 3;
    /** The cornering enemy this far away for {@link #CORNER_FREE_TICKS} lets the guard run again. */
    public static final double CORNER_FREE_DISTANCE = 6;
    public static final int CORNER_FREE_TICKS = 40;
    public static final double ARRIVED = 4;
    public static final double MOVED = 4;
    public static final double THREAT_NEAR_ARRIVED = 8;
    public static final int MAX_REFUGES_TRIED = 4;
    /** A refuge the guard found no way to is left out for this long. */
    public static final int UNREACHABLE_TICKS = 200;
    /** A safe follower whose leader is farther away than this follows again (as the base follow goal starts), */
    public static final double FOLLOW_FROM = 10;
    /** until it is this close. */
    public static final double FOLLOW_UNTIL = 6;
    /** Refuge groups, best first. */
    public static final int CLERIC = 0;
    public static final int BELL = 1;
    public static final int GUARD = 2;

    private RetreatRules() {}

    public enum Phase { FLEE, REST, CORNERED }

    public enum End { NONE, HEALED, GAVE_UP, STALLED }

    /** The health percentage a retreat ends at: never at or below the start limit, never above 100. */
    public static int effectiveReturn(int belowPercent, int returnPercent) {
        return Math.min(100, Math.max(returnPercent, belowPercent + 1));
    }

    public static float percent(float health, float maxHealth) {
        return maxHealth <= 0 ? 100 : health / maxHealth * 100f;
    }

    /** True while the guard is below the start limit (strictly). */
    public static boolean below(float health, float maxHealth, int belowPercent) {
        return percent(health, maxHealth) < belowPercent;
    }

    /**
     * @param blocked one of the exclusions: a post, a vehicle that is not the guard's own mount
     * @param noStartUntil tick before which a guard that gave up does not start again
     */
    public static boolean shouldStart(boolean enabled, float health, float maxHealth, int belowPercent, boolean inFight,
                                      boolean blocked, long now, long noStartUntil) {
        return enabled && !blocked && now >= noStartUntil && inFight && below(health, maxHealth, belowPercent);
    }

    public static boolean inFight(boolean hasTarget, boolean hurtByLivingRecently) {
        return hasTarget || hurtByLivingRecently;
    }

    public static boolean hurtRecently(long now, long hurtTick, boolean hasAttacker) {
        return hasAttacker && now - hurtTick < RECENT_TICKS;
    }

    /** Safe: nobody hurt the guard lately and no threat within the threat radius (a negative distance means none). */
    public static boolean safe(boolean hurtRecently, double nearestThreatDistance) {
        return !hurtRecently && (nearestThreatDistance < 0 || nearestThreatDistance > THREAT_RADIUS);
    }

    /**
     * @param unsafeSince tick the guard stopped being safe, or -1 while it is safe
     * @param safeSince tick it became safe, or -1 while it is not
     * @param lastRise tick of the last health gain (or of the start)
     */
    public static End end(float health, float maxHealth, int belowPercent, int returnPercent, long now, long unsafeSince,
                          long safeSince, long lastRise, int giveUpSeconds) {
        if (percent(health, maxHealth) >= effectiveReturn(belowPercent, returnPercent)) return End.HEALED;
        if (unsafeSince >= 0 && now - unsafeSince >= giveUpSeconds * 20L) return End.GAVE_UP;
        if (safeSince >= 0 && now - Math.max(safeSince, lastRise) >= STALL_TICKS) return End.STALLED;
        return End.NONE;
    }

    /** One place the guard could run to. {@code threatDistance} is how far the nearest threat is from it (infinite if none). */
    public record Candidate(int group, double distance, double threatDistance) {}

    /**
     * Worth running to: not too far, not closer to the threat than to the guard, and the threat so far from it that the
     * guard could rest anywhere within {@link #ARRIVED} of it. Otherwise an arrived guard would choose the same refuge
     * again and stand there while the enemy walks up.
     */
    public static boolean usable(Candidate c, double maxDistance) {
        return c.distance() <= maxDistance && c.threatDistance() >= c.distance() && c.threatDistance() >= THREAT_NEAR_ARRIVED + ARRIVED;
    }

    /**
     * Indexes into {@code candidates} in the order to try them: best group first, then nearest. A candidate beyond
     * {@code maxDistance} or that the threat is too close to (see {@link #usable}) is skipped. At most {@link #MAX_REFUGES_TRIED}.
     */
    public static List<Integer> rank(List<Candidate> candidates, double maxDistance) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            if (usable(candidates.get(i), maxDistance)) order.add(i);
        }
        order.sort(Comparator.<Integer>comparingInt(i -> candidates.get(i).group())
                .thenComparingDouble(i -> candidates.get(i).distance()).thenComparingInt(i -> i));
        return order.size() > MAX_REFUGES_TRIED ? new ArrayList<>(order.subList(0, MAX_REFUGES_TRIED)) : order;
    }

    /** The enemy stands between the guard and the refuge it runs to: it turns away. An enemy at its heels does not count. */
    public static boolean cutOff(Candidate c) {
        return c.threatDistance() < c.distance();
    }

    /** A moving refuge (cleric, guard) that moved more than {@link #MOVED} blocks since the path was made. */
    public static boolean refugeMoved(double movedDistance) {
        return movedDistance > MOVED;
    }

    public static boolean arrived(double distance) {
        return distance <= ARRIVED;
    }

    /** An arrived guard picks another refuge when a threat comes this close. */
    public static boolean threatBreaksRest(boolean arrived, double nearestThreatDistance) {
        return arrived && nearestThreatDistance >= 0 && nearestThreatDistance < THREAT_NEAR_ARRIVED;
    }

    /** Cornered: a threat in reach and the guard found no way out several times in a row. */
    public static boolean cornered(double nearestThreatDistance, int failedAttempts) {
        return nearestThreatDistance >= 0 && nearestThreatDistance <= CORNER_REACH && failedAttempts >= CORNER_FAILURES;
    }

    /** A resting follower lets the normal follow (and its teleport) run until it is back with its leader. */
    public static boolean followsLeader(boolean resting, double leaderDistance, boolean wasFollowing) {
        return resting && leaderDistance > (wasFollowing ? FOLLOW_UNTIL : FOLLOW_FROM);
    }

    /** The cornering enemy is dead, or has been farther than {@link #CORNER_FREE_DISTANCE} for {@link #CORNER_FREE_TICKS}. */
    public static boolean corneredOver(boolean enemyAlive, long farSince, long now) {
        return !enemyAlive || farSince >= 0 && now - farSince >= CORNER_FREE_TICKS;
    }
}
