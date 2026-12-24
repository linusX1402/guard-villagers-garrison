package io.github.linusx1402.garrison.settlement;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * Remembers per dimension and chunk that a village search found nothing, so guards and events that ask again and again
 * about the same wilderness chunk do not repeat the point-of-interest search. An entry lives {@code ttl} ticks. The ticks
 * and the lifetime are parameters so the logic runs without a world or a loaded config. Not saved.
 */
public final class NoVillageCache {
    /** Entries are dropped by expiry sweeps once the map holds this many. */
    private static final int SWEEP_AT = 4096;

    private record Key(ResourceKey<Level> dimension, int x, int z) {}

    private final Map<Key, Long> expires = new HashMap<>();

    /** True while a "nothing here" result for the chunk is still fresh. */
    public boolean isKnownEmpty(ResourceKey<Level> dimension, int chunkX, int chunkZ, long now) {
        Key key = new Key(dimension, chunkX, chunkZ);
        Long until = expires.get(key);
        if (until == null) return false;
        if (now >= until) {
            expires.remove(key);
            return false;
        }
        return true;
    }

    /** Remembers an empty search for {@code ttl} ticks; a ttl of 0 or less remembers nothing. */
    public void rememberEmpty(ResourceKey<Level> dimension, int chunkX, int chunkZ, long now, int ttl) {
        if (ttl <= 0) return;
        if (expires.size() >= SWEEP_AT) expires.values().removeIf(until -> now >= until);
        expires.put(new Key(dimension, chunkX, chunkZ), now + ttl);
    }

    /** Forgets every entry within {@code chunks} chunks of the given chunk (a village appeared nearby). */
    public void invalidateNear(ResourceKey<Level> dimension, int chunkX, int chunkZ, int chunks) {
        if (expires.isEmpty()) return;
        expires.keySet().removeIf(k -> k.dimension().equals(dimension)
                && Math.abs(k.x() - chunkX) <= chunks
                && Math.abs(k.z() - chunkZ) <= chunks);
    }

    public int size() {
        return expires.size();
    }

    public void clear() {
        expires.clear();
    }
}
