package io.github.linusx1402.garrison.rules;

/**
 * Per guard: tracks one fight and the pause between combat drinks. A fight ends after {@link PotionRules#FIGHT_PAUSE} ticks
 * without a target or a hit from a mob. The pause starts at a finished drink (or, shorter, an interrupted one) and does not reset
 * with the fight. Feed it ticks and events.
 */
public final class FightState {
    private int idleTicks = PotionRules.FIGHT_PAUSE;
    private int pauseLeft;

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
        pauseLeft = Math.max(0, pauseLeft - elapsed);
    }

    /** A combat drink was finished: no new one for {@code pauseTicks}. */
    public void drinkFinished(int pauseTicks) {
        pauseLeft = pauseTicks;
        idleTicks = 0;
    }

    /** A combat drink was interrupted: wait {@link PotionRules#INTERRUPT_PAUSE} ticks before trying again. */
    public void drinkInterrupted() {
        pauseLeft = Math.max(pauseLeft, PotionRules.INTERRUPT_PAUSE);
    }

    public boolean paused() {
        return pauseLeft > 0;
    }

    public boolean inFight() {
        return idleTicks < PotionRules.FIGHT_PAUSE;
    }

    public void reset() {
        idleTicks = PotionRules.FIGHT_PAUSE;
        pauseLeft = 0;
    }
}
