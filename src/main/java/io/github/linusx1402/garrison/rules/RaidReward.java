package io.github.linusx1402.garrison.rules;

/** Renown for a won raid: grows with the raid's Bad Omen level. */
public final class RaidReward {
    private RaidReward() {}

    /** Level is clamped to 1..5 (unknown or lower counts as 1): {@code first + (level - 1) * perLevel}. */
    public static double amount(int omenLevel, double first, double perLevel) {
        int level = Math.max(1, Math.min(5, omenLevel));
        return first + (level - 1) * perLevel;
    }
}
