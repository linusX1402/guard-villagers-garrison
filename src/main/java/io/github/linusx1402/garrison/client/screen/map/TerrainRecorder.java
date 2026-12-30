package io.github.linusx1402.garrison.client.screen.map;

import net.minecraft.client.multiplayer.ClientLevel;

/**
 * Remembers the terrain of every chunk the client loads, also while no map is open. Chunk loads queue the chunk; each
 * client tick samples a few. A chunk that is about to unload is sampled once more (a small budget per tick, so leaving a
 * dimension does not stall). Client thread only; the world is read here and nowhere else.
 */
public final class TerrainRecorder {
    static final int PER_TICK = 6;
    static final int UNLOADS_PER_TICK = 8;

    private static final SampleQueue QUEUE = new SampleQueue();
    private static final long[] BATCH = new long[PER_TICK];
    private static final byte[] PACKED = new byte[TerrainRegion.TILE_BYTES];
    private static ClientLevel level;
    private static String dim = "";
    private static int unloadsThisTick;

    private TerrainRecorder() {}

    public static void onChunkLoad(ClientLevel l, int cx, int cz) {
        switchTo(l);
        QUEUE.add(MapTiles.key(cx, cz));
    }

    public static void onChunkUnload(ClientLevel l, int cx, int cz) {
        switchTo(l);
        QUEUE.remove(MapTiles.key(cx, cz));
        if (unloadsThisTick >= UNLOADS_PER_TICK) return;
        unloadsThisTick++;
        sample(cx, cz);
    }

    public static void tick(ClientLevel l) {
        unloadsThisTick = 0;
        if (l == null) {
            reset();
            return;
        }
        switchTo(l);
        int n = QUEUE.poll(BATCH, PER_TICK);
        for (int i = 0; i < n; i++) sample(MapTiles.keyX(BATCH[i]), MapTiles.keyZ(BATCH[i]));
    }

    /** Forgets the level (leaving the world). */
    public static void reset() {
        QUEUE.clear();
        level = null;
        dim = "";
    }

    private static void switchTo(ClientLevel l) {
        if (l == level) return;
        QUEUE.clear();
        level = l;
        dim = l.dimension().identifier().toString();
    }

    private static void sample(int cx, int cz) {
        TerrainMemory memory = TerrainMemory.current();
        if (memory == null || level == null) return;
        if (TerrainSampler.sampleChunkPacked(level, cx, cz, PACKED)) memory.record(dim, cx, cz, PACKED);
    }
}
