package io.github.linusx1402.garrison.rules;

/**
 * Per guard: tracks one fight so a guard drinks at most one combat potion per fight. A fight ends after
 * {@link PotionRules#FIGHT_PAUSE} ticks without a target or a hit from a mob. Feed it ticks and events.
 */
public final class FightState {
    private int idleTicks = PotionRules.FIGHT_PAUSE;
    private boolean drank;

    /**
     * @param elapsed ticks since the last call
     * @param hasTarget the guard has a target
     * @param hitByMob a mob hit the guard since the last call
     * @param drinking a combat drink is running; the target it cleared itself doesn't end the fight
     */
    public void tick(int elapsed, boolean hasTarget, boolean hitByMob, boolean drinking) {
        if (hasTarget || hitByMob) {
            idleTicks = 0;
        } else if (!drinking) {
            idleTicks = Math.min(PotionRules.FIGHT_PAUSE, idleTicks + elapsed);
        }
        if (idleTicks >= PotionRules.FIGHT_PAUSE) {
            drank = false;
        }
    }

    /** A combat drink was finished. An interrupted drink is not reported, so it may be tried again. */
    public void drinkFinished() {
        drank = true;
        idleTicks = 0;
    }

    public boolean drankThisFight() {
        return drank;
    }

    public boolean inFight() {
        return idleTicks < PotionRules.FIGHT_PAUSE;
    }

    public void reset() {
        idleTicks = PotionRules.FIGHT_PAUSE;
        drank = false;
    }
}
