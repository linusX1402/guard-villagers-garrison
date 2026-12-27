package io.github.linusx1402.garrison.rules;

/** Pure rule for the regeneration of a guard that has not fought for a while. */
public final class RecoveryRule {
    private RecoveryRule() {}

    public static boolean ready(long now, long lastCombat, int delaySeconds) {
        return now - lastCombat >= (long) delaySeconds * 20L;
    }
}
