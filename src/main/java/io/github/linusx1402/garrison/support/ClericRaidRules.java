package io.github.linusx1402.garrison.support;

/** Pure rules of clerics healing in raids, kept free of Minecraft types so they can be unit tested. */
public final class ClericRaidRules {
    /** No raid heal recorded for this cleric. */
    public static final long NEVER = Long.MIN_VALUE;

    private ClericRaidRules() {}

    /** The raid rules replace the base ones only while a raid is on and the feature is not off (0 seconds). */
    public static boolean applies(boolean raid, int seconds) {
        return raid && seconds > 0;
    }

    /** The base mod's heals-per-day limit, or no limit while the raid rules apply. */
    public static int limit(boolean raid, int seconds, int original) {
        return applies(raid, seconds) ? Integer.MAX_VALUE : original;
    }

    /** One raid heal per {@code seconds}; a last heal in the future (another world's clock) counts as over. */
    public static boolean ready(long lastHeal, long now, int seconds) {
        return lastHeal == NEVER || now < lastHeal || now - lastHeal >= seconds * 20L;
    }
}
