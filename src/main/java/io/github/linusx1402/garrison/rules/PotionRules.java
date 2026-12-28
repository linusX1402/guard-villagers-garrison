package io.github.linusx1402.garrison.rules;

import java.util.EnumSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Pure rules for when a guard drinks a combat potion or a fire resistance potion. */
public final class PotionRules {
    /** An enemy that does not target the guard only blocks a combat drink this close (blocks). */
    public static final double BLOCK_NEAR = 3.0;
    /** Enemies counted for the "minimum enemies" rule at level 0 are within this many blocks. */
    public static final double COUNT_RADIUS = 16.0;
    /** Pause (ticks) after a combat drink that was interrupted, at every level. */
    public static final int INTERRUPT_PAUSE = 100;
    /** This many enemies nearby (vexes not counted) make a fight serious; also the "outnumbered" count. */
    public static final int SERIOUS_COUNT = 3;
    /** Ticks without a target or a hit after which a fight is over. */
    public static final int FIGHT_PAUSE = 200;
    /** Fire resistance: burning for more than this many ticks is worth a drink. */
    public static final int FIRE_MIN_TICKS = 60;
    /** Fire resistance: burning for at most this many ticks is never worth a drink. */
    public static final int FIRE_END_TICKS = 40;
    /** Fire resistance: below this health fraction a fire of more than {@link #FIRE_END_TICKS} is worth a drink. */
    public static final float FIRE_LOW_HEALTH = 0.5f;
    /** Ticks a drink takes. */
    public static final int DRINK_TICKS = 32;

    private PotionRules() {}

    /**
     * How eager guards are to drink: 0 outside a raid, 1 in waves 0-2, 2 in waves 3-4, 3 from wave 5 on.
     * @param wave groups the raid has spawned so far
     */
    public static int level(boolean raidActive, int wave) {
        if (!raidActive) return 0;
        return wave >= 5 ? 3 : wave >= 3 ? 2 : 1;
    }

    /** An enemy that targets the guard must be at least this far (blocks) for a drink to start. */
    public static double minTargetingDistance(int level) {
        return switch (level) {
            case 0 -> 6.0;
            case 1 -> 5.0;
            case 2 -> 4.0;
            default -> 3.0;
        };
    }

    /** Minimum enemies near (vexes not counted); at level 0 one strong enemy is enough as well. */
    public static int minEnemies(int level) {
        return level == 0 ? 5 : 1;
    }

    /** Combat effects a guard may have at once and still start another drink. */
    public static int maxEffects(int level) {
        return level >= 2 ? 2 : 1;
    }

    /** Ticks after a finished combat drink before the next one may start. */
    public static int pauseTicks(int level) {
        return switch (level) {
            case 0 -> 600;
            case 1 -> 400;
            case 2 -> 200;
            default -> 100;
        };
    }

    /** Enemies farther than this (blocks) are no reason to drink yet. */
    public static double watch(int level) {
        return level >= 2 ? 32.0 : 24.0;
    }

    /** Enemies within this many blocks count for {@link #minEnemies}. */
    public static double countRadius(int level) {
        return level == 0 ? COUNT_RADIUS : watch(level);
    }

    /**
     * @param enemiesNear enemies within {@link #countRadius} that count (no vexes, no low priority targets)
     * @param nearestTargeting distance of the nearest enemy that targets this guard, or infinity
     * @param nearestOther distance of the nearest enemy that does not target it (a vex only if it targets it), or infinity
     * @param activeEffects combat effects running, counted by kind ({@link #availableKinds})
     * @param paused the pause after the last drink is still running ({@link FightState})
     */
    public static boolean canStart(int level, int enemiesNear, boolean strongNear, double nearestTargeting,
            double nearestOther, int activeEffects, boolean busy, boolean retreating, boolean paused) {
        boolean enough = enemiesNear >= minEnemies(level) || (level == 0 && strongNear && enemiesNear >= 1);
        return enough && nearestTargeting >= minTargetingDistance(level) && nearestOther >= BLOCK_NEAR
                && activeEffects < maxEffects(level) && !busy && !retreating && !paused;
    }

    /**
     * Kinds that may be picked: stored ones whose own effect is not running. With an effect already running, turtle master only
     * on a post (its slowness would undo swiftness).
     */
    public static Set<PotionKind> availableKinds(Set<PotionKind> stored, Set<PotionKind> active, boolean onPost) {
        Set<PotionKind> out = EnumSet.noneOf(PotionKind.class);
        for (PotionKind k : stored) {
            if (k == PotionKind.FIRE_RESISTANCE || active.contains(k)) continue;
            if (k == PotionKind.TURTLE_MASTER && !active.isEmpty() && !onPost) continue;
            out.add(k);
        }
        return out;
    }

    /** Best fit first. Never strength for ranged; turtle master only on a post or when outnumbered. */
    public static @Nullable PotionKind pick(boolean ranged, boolean onPost, boolean outnumbered,
            Set<PotionKind> available) {
        if (!ranged && available.contains(PotionKind.STRENGTH)) {
            return PotionKind.STRENGTH;
        }
        if (available.contains(PotionKind.SWIFTNESS)) {
            return PotionKind.SWIFTNESS;
        }
        if ((onPost || outnumbered) && available.contains(PotionKind.TURTLE_MASTER)) {
            return PotionKind.TURTLE_MASTER;
        }
        return null;
    }

    /** {@code enemies} must not count vexes. */
    public static boolean outnumbered(int enemies, int guardsNear) {
        return enemies >= SERIOUS_COUNT && enemies > guardsNear;
    }

    public static boolean fireNeed(boolean inLava, int onFireTicks, float healthFraction, boolean inWater,
            boolean inRain, boolean hasFireResistance) {
        if (hasFireResistance) {
            return false;
        }
        if (inLava) {
            return true;
        }
        if (inWater || inRain) {
            return false;
        }
        return onFireTicks > FIRE_MIN_TICKS
                || (onFireTicks > FIRE_END_TICKS && healthFraction < FIRE_LOW_HEALTH);
    }
}
