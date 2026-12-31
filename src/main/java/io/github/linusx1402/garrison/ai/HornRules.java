package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.model.GuardRole;

/** Pure rules for the goat horn: when a guard blows it, and who comes. */
public final class HornRules {
    /** Enemies this close to the target make up the fight. */
    public static final double FIGHT_RADIUS = 12.0;
    /** A target this close is fought right away; no time for a horn. */
    public static final double MIN_DISTANCE = 6.0;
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

    /** True when a guard that just took a new target stops to blow its horn first. */
    public static boolean mayBlow(boolean serious, double distanceToTarget, boolean hasTarget, boolean hurtRecently,
                                  boolean retreatingOrEvading, boolean onBackSeat, boolean cooledDown) {
        return serious && distanceToTarget > MIN_DISTANCE && !hasTarget && !hurtRecently && !retreatingOrEvading
                && !onBackSeat && cooledDown;
    }

    /**
     * A guard that answers a horn: home, area, post, stay, camp and unassigned (stray) guards that are free: not following,
     * not holding for a leader, not fighting, not answering a call already, not retreating.
     */
    public static boolean mayAnswer(GuardRole role, boolean following, boolean holdingForLeader, boolean hasTarget,
                                    boolean answering, boolean retreating, boolean related) {
        if (role == GuardRole.PATROL || role == GuardRole.CAMP_ROUTE) return false;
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
