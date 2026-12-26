package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.MountKind;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A short-lived cache of mounted duty check results, pure. An entry is found by (dimension, owner, shape id) and is only
 * a hit while its content hash is the same: a changed shape drops the entry. Entries expire after a number of game
 * ticks; expired ones are evicted whenever a value is put, and the map never holds more than {@link #MAX_ENTRIES}.
 */
public final class RideCheckCache<V> {
    public static final int MAX_ENTRIES = 256;

    /** @param owner the territory id, or the owner of a camp; @param shape the id of the shape; @param hash its content */
    public record Key(String dimension, UUID owner, UUID shape, int hash, MountKind kind) {
        /** For a horse. */
        public Key(String dimension, UUID owner, UUID shape, int hash) {
            this(dimension, owner, shape, hash, MountKind.HORSE);
        }

        Slot slot() {
            return new Slot(dimension, owner, shape, kind);
        }
    }

    private record Slot(String dimension, UUID owner, UUID shape, MountKind kind) {}

    private record Entry<V>(int hash, V value, long storedAt, long expiresAt) {}

    private final Map<Slot, Entry<V>> entries = new HashMap<>();

    /** The cached value, or empty when there is none, it expired, the shape changed, or the clock went back. */
    public Optional<V> get(Key key, long now) {
        Entry<V> e = entries.get(key.slot());
        if (e == null) return Optional.empty();
        if (e.hash() != key.hash() || now >= e.expiresAt() || now < e.storedAt()) {
            entries.remove(key.slot());
            return Optional.empty();
        }
        return Optional.of(e.value());
    }

    /** Stores a value for {@code ttlTicks} (nothing for 0 or less). Replaces the entry of the same shape, evicts expired ones. */
    public void put(Key key, V value, long now, long ttlTicks) {
        if (ttlTicks <= 0) {
            entries.remove(key.slot());
            return;
        }
        for (Iterator<Entry<V>> it = entries.values().iterator(); it.hasNext(); ) {
            Entry<V> e = it.next();
            if (now >= e.expiresAt() || now < e.storedAt()) it.remove();
        }
        entries.remove(key.slot());
        while (entries.size() >= MAX_ENTRIES) {
            Slot oldest = null;
            long oldestAt = Long.MAX_VALUE;
            for (Map.Entry<Slot, Entry<V>> e : entries.entrySet()) {
                if (e.getValue().storedAt() < oldestAt) {
                    oldestAt = e.getValue().storedAt();
                    oldest = e.getKey();
                }
            }
            entries.remove(oldest);
        }
        entries.put(key.slot(), new Entry<>(key.hash(), value, now, now + ttlTicks));
    }

    public int size() {
        return entries.size();
    }

    public void clear() {
        entries.clear();
    }
}
