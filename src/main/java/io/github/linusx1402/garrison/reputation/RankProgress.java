package io.github.linusx1402.garrison.reputation;

/** What a player still needs for the commander rank. {@code mayConfirm} is false once the rank is held. */
public record RankProgress(double reputation, double threshold, int kills, int requiredKills,
                           boolean raidWon, boolean mayConfirm, boolean commander) {
    public boolean reputationMet() {
        return reputation >= threshold;
    }

    public boolean serviceMet() {
        return raidWon || kills >= requiredKills;
    }
}
