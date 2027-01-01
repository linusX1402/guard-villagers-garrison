package io.github.linusx1402.garrison.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class LandSnapshotsTest {
    private static Set<ChunkPos> row(int x, int z, int n) {
        Set<ChunkPos> s = new java.util.HashSet<>();
        for (int i = 0; i < n; i++) s.add(new ChunkPos(x + i, z));
        return s;
    }

    @Test
    void nearestSettlementsComeFirstAndWholeOnes() {
        UUID near = new UUID(0, 1), mid = new UUID(0, 2), far = new UUID(0, 3);
        Map<UUID, Set<ChunkPos>> all = new LinkedHashMap<>();
        all.put(far, row(500, 0, 5));
        all.put(near, row(3, 0, 5));
        all.put(mid, row(40, 0, 5));
        var out = LandSnapshots.select(new ChunkPos(0, 0), all, 100, 100, 100);
        assertEquals(List.of(near, mid, far), List.copyOf(out.keySet()));
        assertEquals(5, out.get(near).size());
    }

    @Test
    void theChunkLimitCutsTheLastSettlementNeverANearerOne() {
        UUID a = new UUID(0, 1), b = new UUID(0, 2), c = new UUID(0, 3);
        Map<UUID, Set<ChunkPos>> all = new LinkedHashMap<>();
        all.put(a, row(2, 0, 4));
        all.put(b, row(10, 0, 4));
        all.put(c, row(20, 0, 4));
        var out = LandSnapshots.select(new ChunkPos(0, 0), all, 6, 100, 100);
        assertEquals(4, out.get(a).size());
        assertEquals(2, out.get(b).size());
        assertTrue(out.get(b).contains(new ChunkPos(10, 0).pack()) && out.get(b).contains(new ChunkPos(11, 0).pack()));
        assertFalse(out.containsKey(c));
    }

    @Test
    void theSettlementAndPerSettlementLimitsHold() {
        Map<UUID, Set<ChunkPos>> all = new LinkedHashMap<>();
        for (int i = 1; i <= 10; i++) all.put(new UUID(0, i), row(i * 3, 0, 8));
        var out = LandSnapshots.select(new ChunkPos(0, 0), all, 1000, 3, 5);
        assertEquals(3, out.size());
        out.values().forEach(l -> assertEquals(5, l.size()));
        assertTrue(out.containsKey(new UUID(0, 1)));
    }

    @Test
    void thousandsOfSettlementsStayCheap() {
        Random rnd = new Random(7);
        Map<UUID, Set<ChunkPos>> all = new LinkedHashMap<>();
        for (int i = 0; i < 3000; i++) all.put(new UUID(0, i), row(rnd.nextInt(20000) - 10000, rnd.nextInt(20000) - 10000, 40));
        ChunkPos centre = new ChunkPos(0, 0);
        long oldNs = 0, newNs = 0;
        for (int round = 0; round < 8; round++) {
            long t0 = System.nanoTime();
            oldSelect(centre, all);
            long t1 = System.nanoTime();
            LandSnapshots.select(centre, all, 16384, 512, 1024);
            long t2 = System.nanoTime();
            if (round >= 3) {
                oldNs += t1 - t0;
                newNs += t2 - t1;
            }
        }
        System.out.println("BENCH 3000 settlements x 40 chunks: before " + oldNs / 5 / 1000 + " us, after " + newNs / 5 / 1000 + " us");
        assertTrue(newNs < oldNs);
    }

    /** The previous algorithm: every chunk of every settlement sorted by distance. */
    private static int oldSelect(ChunkPos centre, Map<UUID, Set<ChunkPos>> all) {
        record Near(UUID owner, ChunkPos chunk, long distance) {}
        List<Near> near = new ArrayList<>();
        for (var e : all.entrySet()) {
            for (ChunkPos c : e.getValue()) {
                long dx = c.x() - centre.x();
                long dz = c.z() - centre.z();
                near.add(new Near(e.getKey(), c, dx * dx + dz * dz));
            }
        }
        near.sort(Comparator.comparingLong(Near::distance).thenComparingLong(n -> n.chunk().pack()));
        return near.size();
    }
}
