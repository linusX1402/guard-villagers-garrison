package io.github.linusx1402.garrison.settlement;

import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** The pure rules of {@link SettlementZones}: which zone a spot is in, when a warning repeats, when a banner shows again. */
public final class ZoneLogic {
    /** Ticks between two warnings while a player stays in the outskirts (10 seconds). */
    public static final int WARN_INTERVAL = 200;
    /** Ticks before the banner of the same settlement shows again (60 seconds). */
    public static final int BANNER_COOLDOWN = 1200;

    public enum Zone { NONE, OUTSKIRTS, INSIDE }

    /** A settlement as the zone logic sees it: horizontal distance to the player, inner radius and outer reach. */
    public record Candidate<T>(T id, double distance, int radius, int reach) {}

    /** The zone found and the settlement it belongs to. */
    public record Found<T>(T id, Zone zone) {}

    private ZoneLogic() {}

    public static Zone zoneOf(double distance, int radius, int reach) {
        if (distance <= radius) return Zone.INSIDE;
        return distance <= Math.max(radius, reach) ? Zone.OUTSKIRTS : Zone.NONE;
    }

    /** Inside any settlement wins (the nearest of those); else the nearest settlement whose outskirts contain the spot. */
    public static <T> @Nullable Found<T> find(List<Candidate<T>> candidates) {
        Candidate<T> inside = null;
        Candidate<T> outskirts = null;
        for (Candidate<T> c : candidates) {
            switch (zoneOf(c.distance(), c.radius(), c.reach())) {
                case INSIDE -> { if (inside == null || c.distance() < inside.distance()) inside = c; }
                case OUTSKIRTS -> { if (outskirts == null || c.distance() < outskirts.distance()) outskirts = c; }
                case NONE -> {}
            }
        }
        if (inside != null) return new Found<>(inside.id(), Zone.INSIDE);
        return outskirts != null ? new Found<>(outskirts.id(), Zone.OUTSKIRTS) : null;
    }

    /** A warning goes out on entering the zone, and again after {@link #WARN_INTERVAL} ticks of staying. */
    public static boolean warnNow(boolean entered, long now, long lastWarn) {
        return entered || now - lastWarn >= WARN_INTERVAL;
    }

    /** True (and remembers {@code now}) when the banner of {@code id} was not shown within {@link #BANNER_COOLDOWN} ticks. */
    public static <T> boolean bannerAllowed(Map<T, Long> shown, T id, long now) {
        Long last = shown.get(id);
        if (last != null && now - last < BANNER_COOLDOWN) return false;
        shown.put(id, now);
        return true;
    }
}
