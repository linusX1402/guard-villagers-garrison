package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class RideCheckCacheTest {
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID SHAPE = UUID.randomUUID();

    private static RideCheckCache.Key key(String dim, UUID owner, UUID shape, int hash) {
        return new RideCheckCache.Key(dim, owner, shape, hash);
    }

    @Test
    void hitsUntilItExpires() {
        var cache = new RideCheckCache<String>();
        var k = key("overworld", OWNER, SHAPE, 1);
        cache.put(k, "a", 100, 50);
        assertEquals("a", cache.get(k, 100).orElseThrow());
        assertEquals("a", cache.get(k, 149).orElseThrow());
        assertTrue(cache.get(k, 150).isEmpty());
        assertEquals(0, cache.size());
    }

    @Test
    void changedHashDropsTheEntry() {
        var cache = new RideCheckCache<String>();
        cache.put(key("overworld", OWNER, SHAPE, 1), "a", 0, 100);
        assertTrue(cache.get(key("overworld", OWNER, SHAPE, 2), 1).isEmpty());
        assertTrue(cache.get(key("overworld", OWNER, SHAPE, 1), 1).isEmpty(), "the old entry is gone");
    }

    @Test
    void putWithNewHashReplacesTheOldOne() {
        var cache = new RideCheckCache<String>();
        cache.put(key("overworld", OWNER, SHAPE, 1), "a", 0, 100);
        cache.put(key("overworld", OWNER, SHAPE, 2), "b", 1, 100);
        assertEquals(1, cache.size());
        assertEquals("b", cache.get(key("overworld", OWNER, SHAPE, 2), 2).orElseThrow());
    }

    @Test
    void dimensionAndOwnerSeparateEntries() {
        var cache = new RideCheckCache<String>();
        cache.put(key("overworld", OWNER, SHAPE, 1), "a", 0, 100);
        cache.put(key("nether", OWNER, SHAPE, 1), "b", 0, 100);
        cache.put(key("overworld", UUID.randomUUID(), SHAPE, 1), "c", 0, 100);
        assertEquals(3, cache.size());
        assertEquals("a", cache.get(key("overworld", OWNER, SHAPE, 1), 1).orElseThrow());
        assertEquals("b", cache.get(key("nether", OWNER, SHAPE, 1), 1).orElseThrow());
    }

    @Test
    void zeroTtlStoresNothing() {
        var cache = new RideCheckCache<String>();
        cache.put(key("overworld", OWNER, SHAPE, 1), "a", 0, 0);
        assertEquals(0, cache.size());
    }

    @Test
    void putEvictsExpiredEntries() {
        var cache = new RideCheckCache<String>();
        cache.put(key("overworld", OWNER, UUID.randomUUID(), 1), "old", 0, 10);
        cache.put(key("overworld", OWNER, UUID.randomUUID(), 1), "new", 100, 10);
        assertEquals(1, cache.size());
    }

    @Test
    void sizeIsBounded() {
        var cache = new RideCheckCache<Integer>();
        for (int i = 0; i < RideCheckCache.MAX_ENTRIES * 2; i++) {
            cache.put(key("overworld", OWNER, UUID.randomUUID(), i), i, i, 100_000);
        }
        assertEquals(RideCheckCache.MAX_ENTRIES, cache.size());
    }

    @Test
    void clockGoingBackMisses() {
        var cache = new RideCheckCache<String>();
        var k = key("overworld", OWNER, SHAPE, 1);
        cache.put(k, "a", 5000, 1000);
        assertTrue(cache.get(k, 10).isEmpty());
    }
}
