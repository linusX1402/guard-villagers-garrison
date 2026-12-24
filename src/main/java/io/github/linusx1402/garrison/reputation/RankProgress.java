package io.github.linusx1402.garrison.reputation;

/**
 * What a player still needs for the commander rank. {@code mayConfirm} is false once the rank is held.
 * {@code recruitReputation} and {@code convertReputation} are the config breakpoints for recruiting village guards (150)
 * and turning villagers into guards (200); they are shown on the Standing page and do not change the rank logic.
 */
public record RankProgress(double reputation, double threshold, int kills, int requiredKills,
                           boolean raidWon, boolean mayConfirm, boolean commander,
                           double recruitReputation, double convertReputation) {
    public boolean reputationMet() {
        return reputation >= threshold;
    }

    public boolean serviceMet() {
        return raidWon || kills >= requiredKills;
    }

    public boolean recruitMet() {
        return reputation >= recruitReputation;
    }

    public boolean convertMet() {
        return reputation >= convertReputation;
    }
}
