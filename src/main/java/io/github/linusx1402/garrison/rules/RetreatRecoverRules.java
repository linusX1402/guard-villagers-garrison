package io.github.linusx1402.garrison.rules;

/** Pure rules of what a retreating guard does with its hands: backing off behind the shield and drinking potions. */
public final class RetreatRecoverRules {
    /** A guard with a shield backs off facing the threat while it is within this many blocks. */
    public static final double BACK_OFF_RANGE = 6.0;
    /** Once backing off, it keeps doing so up to this far (no flicker at the limit). */
    public static final double BACK_OFF_KEEP = 7.0;

    private RetreatRecoverRules() {}

    public enum Move { BACK_OFF_FACING, RUN }

    /**
     * Shield up and facing while the threat is close, else turn and run. No shield, a shield on cooldown or a mounted guard
     * always runs.
     */
    public static Move move(boolean shieldReady, boolean mounted, double threatDistance, boolean wasBackingOff) {
        if (!shieldReady || mounted) return Move.RUN;
        double limit = wasBackingOff ? BACK_OFF_KEEP : BACK_OFF_RANGE;
        return threatDistance <= limit ? Move.BACK_OFF_FACING : Move.RUN;
    }

    /**
     * Drink one pouch potion: only while retreating and safe (resting), below the return health, with a potion at hand,
     * and when the effect of the last one is over.
     */
    public static boolean shouldDrink(boolean retreating, boolean resting, boolean belowReturn, boolean hasPotion,
            boolean effectActive, boolean busy) {
        return retreating && resting && belowReturn && hasPotion && !effectActive && !busy;
    }

    /** The backing guard got less than this far away from the threat in a check (negative: towards it): it runs instead. */
    public static boolean stuck(double movedAwaySinceCheck) {
        return movedAwaySinceCheck < 0.15;
    }
}
