package io.github.linusx1402.garrison.rules;

import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Pure rules for when a guard drinks a combat potion or a fire resistance potion. */
public final class PotionRules {
    /** Enemies closer than this (blocks) forbid starting a combat drink. */
    public static final double CLOSE = 8.0;
    /** Enemies farther than this (blocks) are no reason to drink yet. */
    public static final double WATCH = 24.0;
    /** This many enemies nearby (vexes not counted) make a fight serious. */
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

    /** {@code enemiesNear} must not count vexes. */
    public static boolean serious(boolean raid, int enemiesNear, boolean strongNear) {
        return raid || enemiesNear >= SERIOUS_COUNT || strongNear;
    }

    /**
     * @param effectActive any combat potion effect (strength, speed, resistance) is running
     * @param busy drinking, eating or using an item
     * @param drankThisFight a combat potion was already finished in the current fight ({@link FightState})
     */
    public static boolean canStart(boolean serious, double nearestEnemyDist, boolean effectActive, boolean busy,
            boolean retreating, boolean drankThisFight) {
        return serious && nearestEnemyDist >= CLOSE && nearestEnemyDist <= WATCH
                && !effectActive && !busy && !retreating && !drankThisFight;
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
