package io.github.linusx1402.garrison.rules;

/**
 * The phases of a spear guard on foot: charge in, step back facing the enemy, charge again, or jab when there is no room.
 * Pure logic with distances and timers as inputs, so it is unit tested; the goal feeds it and acts on the phase.
 *
 * <p>Why: the base mod's charge ends only after its timer and then walks away with its back turned. A hit does not end
 * it, so the guard ran after the knocked-back enemy into its melee range.
 */
public final class SpearFootwork {
    public enum Phase { CHARGE, BACK_OFF, JAB }

    /** Distance the guard backs off to before charging again, in blocks. */
    public static final double CHARGE_DISTANCE = 5.5;
    /** Longest a back-off lasts, in ticks (1.5 s). */
    public static final int BACK_OFF_LIMIT = 30;
    /** Shortest a jab spell lasts before the guard tries to back off again, in ticks. */
    public static final int JAB_MIN = 20;
    /** Longest a jab spell lasts when the guard could not back off, in ticks. */
    public static final int JAB_LIMIT = 60;

    /** After this many ticks of backing off the guard must have gained {@link #MIN_GAIN} blocks, else the enemy is too fast. */
    public static final int GAIN_CHECK = 12;
    public static final double MIN_GAIN = 0.5;

    private double backOffFrom;
    private boolean outpaced;
    private Phase phase = Phase.CHARGE;
    private int ticks;

    public Phase phase() {
        return phase;
    }

    /** How long to jab: longer when the enemy kept up with the guard, because backing off again would fail again. */
    public int jabTicks() {
        return outpaced ? JAB_LIMIT : JAB_MIN;
    }

    public int ticksInPhase() {
        return ticks;
    }

    public void reset() {
        phase = Phase.CHARGE;
        ticks = 0;
    }

    /**
     * Advances one tick and returns the phase for this tick.
     *
     * @param hit      the spear hit the target within the last few ticks
     * @param distance distance from the guard to the target's body
     * @param nearReach near end of the spear's reach: closer than this the charge is over
     * @param canBack  there is safe, free floor behind the guard
     */
    public Phase tick(boolean hit, double distance, double nearReach, boolean canBack) {
        ticks++;
        if (phase != Phase.BACK_OFF) backOffFrom = distance;
        if (phase == Phase.CHARGE) outpaced = false;
        switch (phase) {
            case CHARGE -> {
                if (hit) {
                    enter(canBack ? Phase.BACK_OFF : Phase.JAB);
                } else if (distance < nearReach) {
                    // The enemy was on the guard before the spear was ready: the next charge would fail the same way.
                    outpaced = true;
                    enter(Phase.JAB);
                }
            }
            case BACK_OFF -> {
                if (distance >= CHARGE_DISTANCE) enter(Phase.CHARGE);
                else if (!canBack) enter(Phase.JAB);
                else if (ticks == GAIN_CHECK && distance < backOffFrom + MIN_GAIN) {
                    outpaced = true;
                    enter(Phase.JAB);
                } else if (ticks >= BACK_OFF_LIMIT) {
                    // Out of time: charge from where we are when there is some room, else the enemy stays on us.
                    enter(distance >= nearReach + 1.0 ? Phase.CHARGE : Phase.JAB);
                }
            }
            case JAB -> {
                if (distance >= CHARGE_DISTANCE) enter(Phase.CHARGE);
                else if (ticks >= JAB_MIN && canBack && distance >= nearReach) enter(Phase.BACK_OFF);
                else if (ticks >= JAB_LIMIT) enter(canBack ? Phase.BACK_OFF : Phase.JAB);
            }
        }
        return phase;
    }

    private void enter(Phase next) {
        phase = next;
        ticks = 0;
    }
}
