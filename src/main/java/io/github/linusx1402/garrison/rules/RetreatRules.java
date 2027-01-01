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
    /** A follower counts as hunted only when the enemy that targets it is this close. */
    public static final double HUNTED_FOLLOWER_RADIUS = 6;
    /** A hostile mob this close with sight hunts the guard whoever it targets. */
    public static final double CLOSE_HUNTER_RADIUS = 8;
    /** A shooter that targets the guard hunts it this far away while it sees it. */
    public static final double SHOOTER_HUNTER_RADIUS = 24;
    /** A mob this close to the friend it targets is held in melee by it. */
    public static final double HELD_BY_FRIEND = 3;
    /** Ticks a guard stays hunted after the enemy was last close and on it (long enough to bridge one scan, short enough to eat soon after). */
    public static final int HUNTED_HOLD_TICKS = 10;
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
    /** A fleeing guard counts as near its leash limit this far inside it. */
    public static final double LEASH_NEAR = 8;
    /** Spots farther than this from a friend get no friend bonus. */
    public static final double FRIEND_REACH = 32;
    /** Threat distances above this stop adding to a spot score. */
    public static final double THREAT_SCORE_CAP = 32;
    public static final double OWN_LAND_BONUS = 6;
    public static final double FRIEND_BONUS = 5;
    /** A spot farther than this from the threat is safe enough to circle through. */
    public static final double CIRCLE_SAFE = 10;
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

    /** Enemies this close to the guard count when a path is checked. */
    public static final double ENEMY_SCAN_RADIUS = 24;
    /** A path node this close to an enemy (horizontally) is dangerous. */
    public static final double PATH_ENEMY_RADIUS = 4;
    /** Enemies farther above or below than this are ignored by the path rule. */
    public static final double PATH_ENEMY_HEIGHT = 4;
    /** The spot behind a helper must have no enemy this close. */
    public static final double HELPER_SPOT_CLEAR = 4;
    /** Helpers this close to each other count as company: each lowers a helper's score by {@link #COMPANY_BONUS}. */
    public static final double COMPANY_RADIUS = 8;
    public static final double COMPANY_BONUS = 3;
    public static final int COMPANY_MAX = 3;
    /** An enemy this close to the guard at a helper makes it plan again. */
    public static final double HELPER_ENEMY_NEAR = 5;
    /** Minimum ticks between two plans at a helper (unless hurried). */
    public static final int HELPER_REPLAN_TICKS = 20;
    /** The sideways step of a detour around enemies. */
    public static final double DETOUR_SIDE = 10;

    private RetreatRules() {}

    /** A position, so the path rule needs no Minecraft types. */
    public record Point(double x, double y, double z) {}

    /**
     * A path is blocked when one of its nodes lies within {@link #PATH_ENEMY_RADIUS} blocks (horizontally; enemies more than
     * {@link #PATH_ENEMY_HEIGHT} higher or lower are ignored) of an enemy AND closer to that enemy than the guard is now. The
     * second part lets a guard that starts next to an enemy leave.
     */
    public static boolean pathBlocked(List<Point> nodes, List<Point> enemies, Point guard) {
        for (Point enemy : enemies) {
            double now = horizontal(guard, enemy);
            for (Point node : nodes) {
                if (Math.abs(node.y() - enemy.y()) > PATH_ENEMY_HEIGHT) continue;
                double d = horizontal(node, enemy);
                if (d <= PATH_ENEMY_RADIUS && d < now) return true;
            }
        }
        return false;
    }

    private static double horizontal(Point a, Point b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    /** A helper's rank value (lower is better): its distance, 3 blocks less for each other helper close to it (at most 3). */
    public static double helperScore(double distance, int companions) {
        return distance - COMPANY_BONUS * Math.min(COMPANY_MAX, Math.max(0, companions));
    }

    /** The spot behind a helper is fit when no enemy stands close to it (a negative distance means no enemy). */
    public static boolean helperSpotFree(double nearestEnemyToSpot) {
        return nearestEnemyToSpot < 0 || nearestEnemyToSpot > HELPER_SPOT_CLEAR;
    }

    /** Refuge groups in the order they are tried: running from a threat helpers come first, resting the old order. */
    public static List<Integer> groupOrder(Phase phase) {
        return phase == Phase.FLEE ? List.of(GUARD, CLERIC, BELL) : List.of(CLERIC, BELL, GUARD);
    }

    /** At a helper: plan again when it left, died or fled, or an enemy comes close; not more often than every 20 ticks unless hurried. */
    public static boolean helperReplan(boolean helperGone, double helperMoved, double nearestThreatDistance, long sinceLastPlan, boolean hurried) {
        boolean wanted = helperGone || helperMoved > MOVED
                || nearestThreatDistance >= 0 && nearestThreatDistance < HELPER_ENEMY_NEAR;
        return wanted && (hurried || sinceLastPlan >= HELPER_REPLAN_TICKS);
    }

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
    public record Candidate(int group, double distance, double threatDistance, boolean outside) {
        public Candidate(int group, double distance, double threatDistance) {
            this(group, distance, threatDistance, false);
        }
    }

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
        return rank(candidates, maxDistance, Phase.REST);
    }

    /** Like {@link #rank(List, double)}, with the group order of {@code phase} (see {@link #groupOrder}). */
    public static List<Integer> rank(List<Candidate> candidates, double maxDistance, Phase phase) {
        List<Integer> groups = groupOrder(phase);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            if (usable(candidates.get(i), maxDistance)) order.add(i);
        }
        order.sort(Comparator.<Integer>comparingInt(i -> candidates.get(i).outside() ? 1 : 0).thenComparingInt(i -> groups.indexOf(candidates.get(i).group()))
                .thenComparingDouble(i -> candidates.get(i).distance()).thenComparingInt(i -> i));
        return order.size() > MAX_REFUGES_TRIED ? new ArrayList<>(order.subList(0, MAX_REFUGES_TRIED)) : order;
    }

    /** Blocks past the leash limit of a place whose distance to the zone is {@code zoneDistance}; negative is inside. */
    public static double leashExcess(double zoneDistance, int leash) {
        return zoneDistance - leash;
    }

    /** True when a guard that far past the limit is close to it or beyond (the cue to circle back). */
    public static boolean nearLimit(double excess) {
        return excess >= -LEASH_NEAR;
    }

    /**
     * Score of a spot to run to; higher is better. Inside the leash always beats outside (the farther out, the worse); then the
     * threat distance, the own settlement's land and the nearness of a friend that can fight (-1: none) count.
     */
    public static double awayScore(double excess, boolean ownLand, double friendDistance, double threatDistance) {
        double score = Math.min(threatDistance, THREAT_SCORE_CAP);
        if (ownLand) score += OWN_LAND_BONUS;
        if (friendDistance >= 0 && friendDistance < FRIEND_REACH) score += FRIEND_BONUS * (1 - friendDistance / FRIEND_REACH);
        return excess <= 0 ? 1000 + score : -excess * 4 + score;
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

    /**
     * Whether a mob hunts the guard: it targets the guard within {@link #THREAT_RADIUS} (shooters: {@link #SHOOTER_HUNTER_RADIUS}, with sight),
     * or it is hostile and within {@link #CLOSE_HUNTER_RADIUS} with sight whoever it targets, unless a friend holds it in melee.
     */
    public static boolean closeHunter(double distance, boolean sight, boolean targetsGuard, boolean shooter, boolean hostile, boolean heldByFriend) {
        if (targetsGuard && distance <= THREAT_RADIUS) return true;
        if (targetsGuard && shooter && sight && distance <= SHOOTER_HUNTER_RADIUS) return true;
        return hostile && sight && !heldByFriend && distance <= CLOSE_HUNTER_RADIUS;
    }

    /** An enemy that targets the guard and is within {@code radius} blocks (a negative distance means there is none). */
    public static boolean hunted(double hunterDistance, double radius) {
        return hunterDistance >= 0 && hunterDistance <= radius;
    }

    /** Until when the guard counts as hunted: {@link #HUNTED_HOLD_TICKS} after the last tick the enemy was close (no flicker). */
    public static long huntedUntil(long now, double hunterDistance, double radius, long previousUntil) {
        return hunted(hunterDistance, radius) ? now + HUNTED_HOLD_TICKS : previousUntil;
    }

    /** A hunted guard is not safe behind friends: it neither rests nor stops at a refuge while that lasts. */
    public static boolean stillHunted(long now, long huntedUntil) {
        return now < huntedUntil;
    }

    /** The give-up timer stands still while a guard that runs is hunted; a cornered guard fights and keeps it. */
    public static boolean holdsGiveUp(boolean hunted, Phase phase) {
        return hunted && phase == Phase.FLEE;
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
