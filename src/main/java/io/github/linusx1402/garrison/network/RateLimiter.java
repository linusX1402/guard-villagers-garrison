package io.github.linusx1402.garrison.network;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Token bucket per player: a short burst is fine, a flood is not. Time is the game tick, passed in, so the
 * class has no Minecraft dependency and tests can drive it. Server thread only.
 */
public final class RateLimiter {
    private record Bucket(double tokens, long tick) {}

    private final double capacity;
    private final double perTick;
    private final Map<UUID, Bucket> buckets = new HashMap<>();

    public RateLimiter(double capacity, double perTick) {
        this.capacity = capacity;
        this.perTick = perTick;
    }

    /** True and one token spent, or false when the player is out of tokens. */
    public boolean tryAcquire(UUID player, long tick) {
        Bucket b = buckets.get(player);
        double tokens = b == null ? capacity : Math.min(capacity, b.tokens + Math.max(0, tick - b.tick) * perTick);
        if (tokens < 1) {
            buckets.put(player, new Bucket(tokens, tick));
            return false;
        }
        buckets.put(player, new Bucket(tokens - 1, tick));
        return true;
    }

    public void forget(UUID player) {
        buckets.remove(player);
    }

    public int tracked() {
        return buckets.size();
    }
}
