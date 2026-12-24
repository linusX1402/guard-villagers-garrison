package io.github.linusx1402.garrison.client.highlight;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Which entity ids glow right now: timed ones (until a tick) and held ones (until released). Pure bookkeeping on a
 * caller-supplied tick count, so it can be tested without a game. Unknown ids are fine; nothing here looks at entities.
 */
public final class HighlightTracker {
    private final Map<Integer, Long> timedUntil = new HashMap<>();
    private final Set<Integer> held = new HashSet<>();

    /** Glows for {@code ticks} from {@code now}; a repeated call restarts the time. */
    public void highlight(int id, long now, int ticks) {
        timedUntil.put(id, now + Math.max(0, ticks));
    }

    public void hold(int id) {
        held.add(id);
    }

    public void release(int id) {
        held.remove(id);
    }

    public boolean isGlowing(int id, long now) {
        if (held.contains(id)) return true;
        Long until = timedUntil.get(id);
        return until != null && now < until;
    }

    /** Drops timed entries that have run out. */
    public void prune(long now) {
        timedUntil.values().removeIf(until -> now >= until);
    }

    public boolean isEmpty() {
        return timedUntil.isEmpty() && held.isEmpty();
    }

    public void clear() {
        timedUntil.clear();
        held.clear();
    }
}
