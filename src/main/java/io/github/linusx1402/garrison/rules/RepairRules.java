package io.github.linusx1402.garrison.rules;

/** Decisions of a guard repairing worn gear at a grindstone, free of Minecraft types. */
public final class RepairRules {
    private RepairRules() {}

    /** True when the item has durability and less than {@code threshold} of it is left. */
    public static boolean needsRepair(int damage, int maxDamage, double threshold) {
        return maxDamage > 0 && (maxDamage - damage) < threshold * maxDamage;
    }

    /** The damage after restoring {@code fraction} of the maximum durability, never below zero (never above full). */
    public static int repairedDamage(int damage, int maxDamage, double fraction) {
        if (maxDamage <= 0) return damage;
        return Math.max(0, damage - (int) Math.ceil(fraction * maxDamage));
    }

    /** True when at least {@code cooldown} ticks passed since {@code last}. */
    public static boolean ready(long now, long last, int cooldown) {
        return now - last >= cooldown;
    }
}
