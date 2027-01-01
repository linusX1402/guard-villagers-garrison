package io.github.linusx1402.garrison.client.screen.map;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;

/**
 * The terrain behind the maps. A cache of 16 x 16 colour tiles, one per chunk the client has loaded, is filled with a small
 * budget per frame (chunks in view first, nearest to its middle first) and refreshed now and then while visible. The
 * picture the widgets draw is composed from the tiles for the current view into one {@link MapTiles#TEX} square texture,
 * and only when the view or a visible tile changed. Unknown terrain stays transparent, so the paper shows through.
 *
 * <p>Owned by the screen (one per screen, the texture id is shared) and closed in {@code Screen.removed()}. Memory is
 * bounded: at most {@link MapTiles#MAX_TILES}.
 */
public final class MapTerrain implements AutoCloseable {
    /** Tiles sampled per frame. */
    static final int TILES_PER_FRAME = 6;
    /** Cost of turning a remembered tile into colours, against {@link #TILES_PER_FRAME} * {@link #LIVE_COST} per frame. */
    static final int REMEMBERED_COST = 1;
    static final int LIVE_COST = 8;
    /** A sampled tile is sampled again after this many ticks while it is in view. */
    static final int REFRESH_TICKS = 100;
    private static final long REQUEUE_NANOS = 150_000_000L;
    /** While tiles come in, the picture is composed at most this often; a moved view is drawn at once. */
    private static final long COMPOSE_NANOS = 100_000_000L;

    private static final class Tile {
        final int[] argb = new int[MapTiles.TILE * MapTiles.TILE];
        long tick;
        /** Sampled from the loaded chunk; false when only taken from the memory. */
        boolean live;
    }

    private final Map<Long, Tile> tiles = new HashMap<>();
    private final int[] pixels = new int[MapTiles.TEX * MapTiles.TEX];
    private final int[] colChunk = new int[MapTiles.TEX];
    private final int[] colOff = new int[MapTiles.TEX];
    private MapTexture texture;
    private ClientLevel level;
    private MapProjection bounds;
    private boolean haveView;
    private int viewX;
    private int viewZ;
    private int viewSpan;
    private boolean dirty;
    private List<Long> queue = List.of();
    private int next;
    private long queuedTick = -1;
    private long queuedNanos;
    private long composedNanos;
    private String dim = "";
    private int memoryVersion = -1;
    private final byte[] packed = new byte[TerrainRegion.TILE_BYTES];

    /**
     * Advances the sampling and recomposes the texture when needed. Call once per frame before drawing
     * {@link MapTexture#ID}; the texture shows the square of {@code span} blocks from ({@code minX}, {@code minZ}).
     */
    public void update(ClientLevel level, MapProjection bounds, int minX, int minZ, int span) {
        if (texture == null) {
            texture = new MapTexture(MapTiles.TEX);
            dirty = true;
        }
        // Another map of the same world keeps the tiles; when they no longer fit in memory, requeue drops the ones farthest from the view.
        if (level != this.level) tiles.clear();
        if (level != this.level || !bounds.equals(this.bounds)) {
            queue = List.of();
            next = 0;
            queuedTick = -1;
            if (level != this.level) dim = level.dimension().identifier().toString();
            this.level = level;
            this.bounds = bounds;
            dirty = true;
        }
        boolean moved = !haveView || minX != viewX || minZ != viewZ || span != viewSpan;
        if (moved) {
            haveView = true;
            viewX = minX;
            viewZ = minZ;
            viewSpan = span;
            dirty = true;
        }
        long now = level.getGameTime();
        long nanos = System.nanoTime();
        TerrainMemory memory = TerrainMemory.current();
        int memVersion = memory == null ? -1 : memory.version();
        boolean exhausted = next >= queue.size();
        boolean tickDue = queuedTick < 0 || now < queuedTick || now - queuedTick >= REFRESH_TICKS
                || memVersion != memoryVersion;
        if ((exhausted && tickDue) || (moved && nanos - queuedNanos >= REQUEUE_NANOS)) {
            memoryVersion = memVersion;
            requeue(now, nanos, memory);
        }
        int budget = TILES_PER_FRAME * LIVE_COST;
        while (budget > 0 && next < queue.size()) {
            long key = queue.get(next++);
            int cx = MapTiles.keyX(key);
            int cz = MapTiles.keyZ(key);
            Tile tile = tiles.get(key);
            boolean created = tile == null;
            if (created) tile = new Tile();
            if (TerrainSampler.isLoaded(level, cx, cz)) {
                budget -= LIVE_COST;
                if (TerrainSampler.sampleChunkPacked(level, cx, cz, packed)) {
                    TerrainSampler.toArgb(packed, tile.argb);
                    if (memory != null) memory.record(dim, cx, cz, packed);
                    tile.tick = now;
                    tile.live = true;
                    if (created) tiles.put(key, tile);
                    dirty = true;
                }
            } else {
                budget -= REMEMBERED_COST;
                if (memory != null && memory.read(dim, cx, cz, packed)) {
                    TerrainSampler.toArgb(packed, tile.argb);
                    tile.tick = now;
                    if (created) tiles.put(key, tile);
                    dirty = true;
                }
            }
        }
        if (dirty && (moved || next >= queue.size() || nanos - composedNanos >= COMPOSE_NANOS)) {
            composedNanos = nanos;
            compose();
            texture.upload(pixels);
            dirty = false;
        }
    }

    /**
     * The chunks in view that are missing or stale, nearest to the middle of the view first: loaded ones are sampled,
     * the others come from the memory when it knows them.
     */
    private void requeue(long now, long nanos, TerrainMemory memory) {
        queuedTick = now;
        queuedNanos = nanos;
        MapTiles.Range r = MapTiles.visible(viewX, viewZ, viewSpan, bounds);
        int cap = MapTiles.cap(r.count());
        if (tiles.size() >= cap) {
            for (long key : MapTiles.farthest(tiles.keySet(), cap - r.count(), viewX + viewSpan / 2.0, viewZ + viewSpan / 2.0)) tiles.remove(key);
        }
        java.util.ArrayList<Long> wanted = new java.util.ArrayList<>();
        for (int cz = r.minZ(); cz <= r.maxZ(); cz++) {
            for (int cx = r.minX(); cx <= r.maxX(); cx++) {
                long key = MapTiles.key(cx, cz);
                Tile tile = tiles.get(key);
                if (TerrainSampler.isLoaded(level, cx, cz)) {
                    if (tile != null && tile.live && now - tile.tick < REFRESH_TICKS && now >= tile.tick) continue;
                    wanted.add(key);
                } else if (tile == null && memory != null && memory.has(dim, cx, cz)) {
                    wanted.add(key);
                }
            }
        }
        queue = MapTiles.nearestFirst(wanted, viewX + viewSpan / 2.0, viewZ + viewSpan / 2.0);
        next = 0;
    }

    private void compose() {
        for (int px = 0; px < MapTiles.TEX; px++) {
            int bx = MapTiles.blockAt(viewX, viewSpan, px);
            colChunk[px] = Math.floorDiv(bx, MapTiles.TILE);
            colOff[px] = Math.floorMod(bx, MapTiles.TILE);
        }
        for (int pz = 0; pz < MapTiles.TEX; pz++) {
            int bz = MapTiles.blockAt(viewZ, viewSpan, pz);
            int cz = Math.floorDiv(bz, MapTiles.TILE);
            int rowBase = Math.floorMod(bz, MapTiles.TILE) * MapTiles.TILE;
            int lastCx = Integer.MIN_VALUE;
            Tile tile = null;
            int row = pz * MapTiles.TEX;
            for (int px = 0; px < MapTiles.TEX; px++) {
                int cx = colChunk[px];
                if (cx != lastCx) {
                    lastCx = cx;
                    tile = tiles.get(MapTiles.key(cx, cz));
                }
                pixels[row + px] = tile == null ? 0 : tile.argb[rowBase + colOff[px]];
            }
        }
    }

    @Override
    public void close() {
        if (texture != null) {
            texture.close();
            texture = null;
        }
        tiles.clear();
        queue = List.of();
        level = null;
        bounds = null;
        haveView = false;
    }
}
