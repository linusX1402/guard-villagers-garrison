package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.model.GuardRole;

/** Pure rules for the goat horn: when a guard blows it, and who comes. */
public final class HornRules {
    /** Enemies this close to the target make up the fight. */
    public static final double FIGHT_RADIUS = 12.0;
    /** An enemy this close makes the guard fall back a little before it blows. */
    public static final double MIN_DISTANCE = 6.0;
    /** Enemies this close to the guard or its target count for a serious fight. */
    public static final double COUNT_RADIUS = 24.0;
    /** The guard falls back to about this far from the enemies. */
    public static final double FALL_BACK_DISTANCE = 9.0;
    /** Ticks of falling back before the guard gives up the spot (blows if nobody is close, else fights on). */
    public static final int FALL_BACK_TICKS = 60;
    /** Nobody this close: the guard may blow. */
    public static final double BLOW_CLEARANCE = 3.0;
    /** A horn that was given up is tried again after this many ticks. */
    public static final int RETRY_TICKS = 200;
    /** How often (ticks) a guard with a horn looks at the fight it is in. */
    public static final int WATCH_INTERVAL = 20;

    /** Goals are only asked on ticks where tick count plus entity id is even, so the id has to be in here, or odd guards never look. */
    public static boolean watchTick(int tickCount, int entityId) {
        return (tickCount + entityId) % WATCH_INTERVAL == 0;
    }
    /** The target change is held for this long at most: falling back and the blow. */
    public static final int HOLD_TICKS = FALL_BACK_TICKS + 30 + 40;
    public static final int MIN_ENEMIES = 3;
    /** A guard hurt this recently (ticks) does not stop to blow. */
    public static final int HURT_TICKS = 40;
    /** Ticks from the first note to the charge. */
    public static final int BLOW_TICKS = 30;

    private HornRules() {}

    /** Three or more enemies around the target, or one strong enemy (ravager, evoker, warden, ...). */
    public static boolean serious(int enemiesNearTarget, boolean strong) {
        return strong || enemiesNearTarget >= MIN_ENEMIES;
    }

    /** True when a guard in a serious fight may start on its horn (not retreating, not on the back seat, not cooling down). */
    public static boolean mayBlow(boolean serious, boolean retreatingOrEvading, boolean onBackSeat, boolean cooledDown) {
        return serious && !retreatingOrEvading && !onBackSeat && cooledDown;
    }

    /** An enemy counts for the fight when it is after guards or villagers, or the guard can see it (not asleep in a cave). */
    public static boolean counts(boolean afterDefenders, boolean visible) {
        return afterDefenders || visible;
    }

    /** The guard falls back first when an enemy is closer than {@link #MIN_DISTANCE} or it was hurt a moment ago. */
    public static boolean needsFallBack(double nearestEnemy, boolean hurtRecently) {
        return nearestEnemy < MIN_DISTANCE || hurtRecently;
    }

    /** The guard blows where it stands when nobody is within {@link #BLOW_CLEARANCE}. */
    public static boolean mayBlowHere(double nearestEnemy) {
        return nearestEnemy > BLOW_CLEARANCE;
    }

    /**
     * A guard that answers a horn: home, area, post, patrol, stay, camp post and unassigned (stray) guards that are free: not following,
     * not holding for a leader, not fighting, not answering a call already, not retreating.
     */
    public static boolean mayAnswer(GuardRole role, boolean following, boolean holdingForLeader, boolean hasTarget,
                                    boolean answering, boolean retreating, boolean related) {
        if (role == GuardRole.CAMP_ROUTE) return false;
        return related && !following && !holdingForLeader && !hasTarget && !answering && !retreating;
    }

    /**
     * Whether a guard belongs to the blower's call: a member of the blower's settlement, or a stray (no settlement and no
     * owner); a blower without a settlement also calls guards of the same owner.
     */
    public static boolean related(boolean sameSettlement, boolean blowerHasSettlement, boolean sameOwner, boolean stray) {
        return stray || (blowerHasSettlement ? sameSettlement : sameOwner);
    }
}
