package io.github.linusx1402.garrison.support;

/** Pure rules of the bell buff, kept free of Minecraft types so they can be unit tested. */
public final class BellBuffRules {
    /** No earlier effect from this bell. */
    public static final long NEVER = Long.MIN_VALUE;

    private BellBuffRules() {}

    /**
     * Whether a ring gives the effect: it needs a raid or a hostile mob near, and the bell's cooldown must be over.
     * A last time in the future (another world's clock) counts as over, so a stale entry can never block a bell.
     */
    public static boolean shouldBuff(boolean raid, boolean hostileNear, long now, long lastBuff, long cooldownTicks) {
        if (!raid && !hostileNear) return false;
        return lastBuff == NEVER || now < lastBuff || now - lastBuff >= cooldownTicks;
    }
}
