package io.github.linusx1402.garrison.rules;

/**
 * How guards deal with a ravager, from the three counters vanilla exposes ({@code getAttackTick}, {@code getStunnedTick},
 * {@code getRoarTick}). Pure, no world access.
 *
 * <p>Vanilla timeline (decompiled {@code Ravager}): a bite sets {@code attackTick = 10}. A blocked bite stuns the ravager for
 * {@code stunnedTick = 40} half of the time. When the stun reaches 0, {@code roarTick = 20}. The roar fires once
 * {@code roarTick} has counted down to 10, so 50 ticks after the stun began: 6 damage and knockback to everyone but ravagers
 * in the ravager's box inflated by 4. The ravager cannot move while any of the three counters is above 0.
 */
public final class RavagerRules {
    /** The roar reaches everything in the ravager's bounding box inflated by this much. */
    public static final double ROAR_RADIUS = 4.0;
    /** Extra room a guard keeps beyond the roar box. */
    public static final double MARGIN = 2.0;
    /** Ticks from the stun to the roar: 40 stun ticks plus the 10 roar ticks before it fires. */
    public static final int STUN_TO_ROAR_TICKS = 50;
    /** Guards attack a stunned ravager for about this long (1.5 s) before they are out of time. */
    public static final int STRIKE_WINDOW_TICKS = 30;
    /** A guard wants to be out of the box this many ticks before the roar. */
    public static final int LEAD_TICKS = 6;
    /** Distance between a guard and the ravager within which a bite can land and the shield goes up. */
    public static final double BITE_REACH = 4.0;

    public enum Phase {
        /** Nothing special: the ravager walks and bites. */
        IDLE,
        /** A bite just landed; the ravager stands still for up to 10 ticks. */
        WINDUP,
        /** Stunned by a blocked bite; the roar follows. */
        STUNNED,
        /** The stun is over, the roar has not fired yet. */
        ROAR_PENDING,
        /** The roar has fired; the ravager still stands still for up to 10 ticks. */
        RECOVER
    }

    private RavagerRules() {}

    public static Phase phase(int attackTick, int stunnedTick, int roarTick) {
        if (stunnedTick > 0) return Phase.STUNNED;
        if (roarTick > 10) return Phase.ROAR_PENDING;
        if (roarTick > 0) return Phase.RECOVER;
        if (attackTick > 0) return Phase.WINDUP;
        return Phase.IDLE;
    }

    /** Ticks until the roar fires: 0 once it has (or when none is coming), {@link Integer#MAX_VALUE} for no roar ahead. */
    public static int ticksToRoar(int attackTick, int stunnedTick, int roarTick) {
        return switch (phase(attackTick, stunnedTick, roarTick)) {
            case STUNNED -> stunnedTick + 10;
            case ROAR_PENDING -> roarTick - 10;
            case RECOVER -> 0;
            case IDLE, WINDUP -> Integer.MAX_VALUE;
        };
    }

    /** Gap between the roar box and a guard: how far outside the ravager's box (per axis, as the box inflates) it stands. */
    public static double gap(double dx, double dz, double ravagerHalfWidth, double guardHalfWidth) {
        double reach = ravagerHalfWidth + guardHalfWidth;
        return Math.max(0, Math.max(Math.abs(dx) - reach, Math.abs(dz) - reach));
    }

    /** The gap a guard wants to end up at. */
    public static double safeGap() {
        return ROAR_RADIUS + MARGIN;
    }

    /**
     * The guard has to start leaving: a roar is coming, it stands inside the safe gap, and what is left of the time only just
     * covers the way out ({@code travelTicks}, from the gap and its speed) plus {@link #LEAD_TICKS}.
     */
    public static boolean mustLeave(Phase phase, int ticksToRoar, double distance, double travelTicks) {
        if (phase != Phase.STUNNED && phase != Phase.ROAR_PENDING) return false;
        if (distance >= safeGap()) return false;
        return ticksToRoar <= travelTicks + LEAD_TICKS;
    }

    /** Ticks a guard needs to cover the way from {@code gap} to the safe gap at {@code blocksPerTick}. */
    public static double travelTicks(double gap, double blocksPerTick) {
        double way = Math.max(0, safeGap() - gap);
        return way / Math.max(0.05, blocksPerTick);
    }

    /** True once the roar is over or none is coming: guards may close in again. */
    public static boolean mayReturn(Phase phase) {
        return phase == Phase.IDLE || phase == Phase.RECOVER || phase == Phase.WINDUP;
    }

    /** True while the guard is still within the time in which it attacks a stunned ravager before leaving. */
    public static boolean withinStrikeWindow(int ticksToRoar) {
        return STUN_TO_ROAR_TICKS - ticksToRoar <= STRIKE_WINDOW_TICKS;
    }

    /** A shield guard blocks while the ravager can bite: ready to attack, a bite just landing, and in reach. */
    public static boolean shieldUp(Phase phase, double distance) {
        return (phase == Phase.IDLE || phase == Phase.WINDUP) && distance <= BITE_REACH;
    }

    /** Hit now: the ravager cannot fight back (stunned, after the roar) or just bit into a shield. */
    public static boolean strikeNow(Phase phase, boolean justBlocked) {
        return switch (phase) {
            case STUNNED, RECOVER -> true;
            case WINDUP -> justBlocked;
            case IDLE, ROAR_PENDING -> false;
        };
    }
}
