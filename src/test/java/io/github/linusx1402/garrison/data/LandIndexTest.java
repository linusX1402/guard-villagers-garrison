package io.github.linusx1402.garrison.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.SettlementLevel;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class LandIndexTest {
    private static final ResourceKey<Level> OW = Level.OVERWORLD;

    private static SettlementLand land(UUID id, ChunkPos... chunks) {
        return new SettlementLand(id, SettlementLevel.OUTPOST, Set.of(chunks), false);
    }

    @Test
    void putOwnerRemove() {
        LandIndex index = new LandIndex();
        UUID a = UUID.randomUUID();
        index.put(OW, land(a, new ChunkPos(0, 0), new ChunkPos(1, 0)));
        assertEquals(Optional.of(a), index.owner(OW, new ChunkPos(1, 0)));
        assertTrue(index.owner(OW, new ChunkPos(2, 0)).isEmpty());
        index.remove(a);
        assertTrue(index.owner(OW, new ChunkPos(0, 0)).isEmpty());
    }

    @Test
    void putAgainReplacesChunks() {
        LandIndex index = new LandIndex();
        UUID a = UUID.randomUUID();
        index.put(OW, land(a, new ChunkPos(0, 0), new ChunkPos(1, 0)));
        index.put(OW, land(a, new ChunkPos(0, 0)));
        assertTrue(index.owner(OW, new ChunkPos(1, 0)).isEmpty());
        assertEquals(Optional.of(a), index.owner(OW, new ChunkPos(0, 0)));
    }

    @Test
    void paddingBetweenTwoOwnersTakesTheEarlier() {
        LandIndex index = new LandIndex();
        UUID early = UUID.randomUUID();
        UUID late = UUID.randomUUID();
        index.put(OW, land(early, new ChunkPos(0, 0)));
        index.put(OW, land(late, new ChunkPos(2, 0)));
        assertEquals(Optional.of(early), index.paddingOwner(OW, new ChunkPos(1, 0)));
        assertEquals(Optional.of(late), index.paddingOwner(OW, new ChunkPos(3, 0)));
        assertTrue(index.paddingOwner(OW, new ChunkPos(0, 0)).isEmpty(), "an owned chunk has no padding owner");
    }

    @Test
    void dimensionsAreIsolated() {
        LandIndex index = new LandIndex();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        index.put(OW, land(a, new ChunkPos(0, 0)));
        index.put(Level.NETHER, land(b, new ChunkPos(0, 0)));
        assertEquals(Optional.of(a), index.owner(OW, new ChunkPos(0, 0)));
        assertEquals(Optional.of(b), index.owner(Level.NETHER, new ChunkPos(0, 0)));
        assertTrue(index.owner(Level.END, new ChunkPos(0, 0)).isEmpty());
        assertTrue(index.paddingOwner(Level.END, new ChunkPos(1, 0)).isEmpty());
    }

    @Test
    void clashKeepsFirstRegisteredAndReportsDropped() {
        LandIndex index = new LandIndex();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertTrue(index.put(OW, land(a, new ChunkPos(0, 0))).isEmpty());
        Set<ChunkPos> dropped = index.put(OW, land(b, new ChunkPos(0, 0), new ChunkPos(5, 5)));
        assertEquals(Set.of(new ChunkPos(0, 0)), dropped);
        assertEquals(Optional.of(a), index.owner(OW, new ChunkPos(0, 0)));
        assertEquals(Optional.of(b), index.owner(OW, new ChunkPos(5, 5)));
        index.remove(b);
        assertEquals(Optional.of(a), index.owner(OW, new ChunkPos(0, 0)));
    }

    @Test
    void freeForIgnoresOwnLand() {
        LandIndex index = new LandIndex();
        UUID a = UUID.randomUUID();
        index.put(OW, land(a, new ChunkPos(0, 0)));
        assertTrue(!index.freeFor(OW, new ChunkPos(1, 1), UUID.randomUUID()));
        assertTrue(index.freeFor(OW, new ChunkPos(1, 1), a));
        assertTrue(index.freeFor(OW, new ChunkPos(2, 0), UUID.randomUUID()));
    }
}
