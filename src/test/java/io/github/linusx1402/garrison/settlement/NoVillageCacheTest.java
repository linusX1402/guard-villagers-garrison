package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class NoVillageCacheTest {
    private static final int TTL = 6000;

    @Test
    void remembersWithinTheWindowAndForgetsAfterIt() {
        NoVillageCache cache = new NoVillageCache();
        assertFalse(cache.isKnownEmpty(Level.OVERWORLD, 3, 4, 100));
        cache.rememberEmpty(Level.OVERWORLD, 3, 4, 100, TTL);
        assertTrue(cache.isKnownEmpty(Level.OVERWORLD, 3, 4, 100));
        assertTrue(cache.isKnownEmpty(Level.OVERWORLD, 3, 4, 100 + TTL - 1));
        assertFalse(cache.isKnownEmpty(Level.OVERWORLD, 3, 4, 100 + TTL));
        assertEquals(0, cache.size(), "an expired entry is dropped when it is asked for");
    }

    @Test
    void isPerChunkAndPerDimension() {
        NoVillageCache cache = new NoVillageCache();
        cache.rememberEmpty(Level.OVERWORLD, 0, 0, 0, TTL);
        assertFalse(cache.isKnownEmpty(Level.OVERWORLD, 1, 0, 1));
        assertFalse(cache.isKnownEmpty(Level.NETHER, 0, 0, 1));
    }

    @Test
    void aVillageNearbyInvalidatesOnlyNearbyChunks() {
        NoVillageCache cache = new NoVillageCache();
        cache.rememberEmpty(Level.OVERWORLD, 0, 0, 0, TTL);
        cache.rememberEmpty(Level.OVERWORLD, 5, 5, 0, TTL);
        cache.rememberEmpty(Level.OVERWORLD, 50, 50, 0, TTL);
        cache.rememberEmpty(Level.NETHER, 0, 0, 0, TTL);
        cache.invalidateNear(Level.OVERWORLD, 2, 2, 5);
        assertFalse(cache.isKnownEmpty(Level.OVERWORLD, 0, 0, 1));
        assertFalse(cache.isKnownEmpty(Level.OVERWORLD, 5, 5, 1));
        assertTrue(cache.isKnownEmpty(Level.OVERWORLD, 50, 50, 1));
        assertTrue(cache.isKnownEmpty(Level.NETHER, 0, 0, 1));
    }

    @Test
    void aLifetimeOfZeroRemembersNothing() {
        NoVillageCache cache = new NoVillageCache();
        cache.rememberEmpty(Level.OVERWORLD, 0, 0, 0, 0);
        assertFalse(cache.isKnownEmpty(Level.OVERWORLD, 0, 0, 0));
        assertEquals(0, cache.size());
    }
}
