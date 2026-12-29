package io.github.linusx1402.garrison.settlement;

import java.util.Map;

/** When a warning repeats and when the name banner of a settlement shows again; used by {@link SettlementZones}. */
public final class BannerCooldown {
    /** Ticks between two warnings while a player stays in the outskirts (10 seconds). */
    public static final int WARN_INTERVAL = 200;
    /** Ticks a player must have been away before the banner of the same settlement shows again (60 seconds). */
    public static final int BANNER_COOLDOWN = 1200;

    private BannerCooldown() {}

    /** A warning goes out on entering the zone, and again after {@link #WARN_INTERVAL} ticks of staying. */
    public static boolean warnNow(boolean entered, long now, long lastWarn) {
        return entered || now - lastWarn >= WARN_INTERVAL;
    }

    /** On entering {@code id}: true unless the player left it less than {@link #BANNER_COOLDOWN} ticks ago. Clears that timer. */
    public static <T> boolean bannerAllowed(Map<T, Long> left, T id, long now) {
        Long since = left.remove(id);
        return since == null || now - since >= BANNER_COOLDOWN;
    }
}
