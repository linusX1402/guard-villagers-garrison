package io.github.linusx1402.garrison.client.screen.map;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TerrainMemoryTest {
    private static byte[] tile(int v) {
        byte[] t = new byte[256];
        java.util.Arrays.fill(t, (byte) v);
        return t;
    }

    private static long files(Path dir) throws IOException {
        if (!Files.exists(dir)) return 0;
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> p.toString().endsWith(".bin")).count();
        }
    }

    @Test
    void recordSaveAndReloadInNewSession(@TempDir Path dir) {
        TerrainMemory a = TerrainMemory.forTest(dir, Runnable::run, 8);
        a.record("minecraft:overworld", -5, 40, tile(7));
        a.tick(); // the load finished at once, the chunk is merged in
        a.saveChanged();
        TerrainMemory b = TerrainMemory.forTest(dir, Runnable::run, 8);
        assertFalse(b.has("minecraft:overworld", -5, 40)); // asks for the load
        b.tick();
        byte[] out = new byte[256];
        assertTrue(b.has("minecraft:overworld", -5, 40));
        assertTrue(b.read("minecraft:overworld", -5, 40, out));
        assertEquals(7, out[100]);
        assertFalse(b.has("minecraft:the_nether", -5, 40));
    }

    @Test
    void evictionSavesChangedRegions(@TempDir Path dir) throws IOException {
        TerrainMemory m = TerrainMemory.forTest(dir, Runnable::run, 2);
        for (int r = 0; r < 5; r++) {
            m.record("d", r * 32, 0, tile(r + 1));
            m.tick();
        }
        assertEquals(2, m.regionsInMemory());
        assertTrue(files(dir) >= 3, "evicted changed regions must be on disk");
        m.shutdown();
        assertEquals(5, files(dir));
        TerrainMemory again = TerrainMemory.forTest(dir, Runnable::run, 8);
        byte[] out = new byte[256];
        again.has("d", 0, 0);
        again.tick();
        assertTrue(again.read("d", 0, 0, out));
        assertEquals(1, out[0]);
    }

    @Test
    void damagedFileIsEmptyAndGetsOverwritten(@TempDir Path dir) throws IOException {
        Path f = dir.resolve("d").resolve("r.0.0.bin");
        Files.createDirectories(f.getParent());
        Files.write(f, new byte[] {1, 2, 3});
        TerrainMemory m = TerrainMemory.forTest(dir, Runnable::run, 4);
        assertFalse(m.has("d", 0, 0));
        m.tick();
        assertFalse(m.has("d", 0, 0));
        m.record("d", 0, 0, tile(9));
        m.saveChanged();
        assertTrue(TerrainRegion.read(Files.readAllBytes(f)).has(0, 0));
    }

    @Test
    void aFailedWriteIsTriedAgain(@TempDir Path dir) throws IOException {
        Path folder = dir.resolve("memory");
        Files.writeString(folder, "a file where the folder should be");
        TerrainMemory m = TerrainMemory.forTest(folder, Runnable::run, 4);
        byte[] tile = new byte[TerrainRegion.TILE_BYTES];
        java.util.Arrays.fill(tile, (byte) 9);
        m.record("minecraft:overworld", 1, 2, tile);
        m.tick();
        m.saveChanged();
        Files.delete(folder);
        m.saveChanged();

        TerrainMemory again = TerrainMemory.forTest(folder, Runnable::run, 4);
        again.has("minecraft:overworld", 1, 2);
        again.tick();
        assertTrue(again.has("minecraft:overworld", 1, 2));
    }

    @Test
    void sampleQueueIsFifoDedupedAndBudgeted() {
        SampleQueue q = new SampleQueue();
        for (int i = 0; i < 10; i++) q.add(i);
        q.add(3);
        q.remove(0);
        assertEquals(9, q.size());
        long[] out = new long[6];
        assertEquals(4, q.poll(out, 4));
        assertEquals(1, out[0]);
        assertEquals(4, out[3]);
        assertEquals(5, q.size());
        assertEquals(5, q.poll(out, 6));
        assertEquals(0, q.size());
    }
}
