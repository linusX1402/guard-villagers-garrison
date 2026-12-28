package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.network.ClientCache;
import io.github.linusx1402.garrison.network.GuardVitals;
import io.github.linusx1402.garrison.network.GuardVitalsPayload.EffectView;
import java.util.List;

/**
 * Absorption, heart style and effects for the guard screens: what the server last pushed to the open screen, else the
 * snapshot the screen was opened with. Effects have no snapshot, so without a push the list is empty. An effect id the
 * client does not know (another mod's) is passed on as is; the widget decides how to draw it.
 */
public final class LiveVitals {
    private static final long NANOS_PER_TICK = 50_000_000L;

    private LiveVitals() {}

    static float absorption(int entityId, GuardVitals snapshot) {
        return ClientCache.vitals(entityId).map(v -> v.payload().absorption()).orElse(snapshot.absorption());
    }

    static int heartStyle(int entityId, GuardVitals snapshot) {
        return ClientCache.vitals(entityId).map(v -> v.payload().heartStyle()).orElse(snapshot.heartStyle());
    }

    /** The effects with the time left already counted down since the payload arrived; expired ones are dropped. */
    public static List<EffectView> effects(int entityId) {
        return ClientCache.vitals(entityId)
                .map(v -> reduce(v.payload().effects(), (System.nanoTime() - v.receivedNanos()) / NANOS_PER_TICK))
                .orElse(List.of());
    }

    static List<EffectView> reduce(List<EffectView> effects, long elapsedTicks) {
        int ticks = (int) Math.min(Integer.MAX_VALUE, Math.max(0, elapsedTicks));
        return effects.stream().map(e -> e.reducedBy(ticks)).filter(e -> e.ticksLeft() != 0).toList();
    }
}
