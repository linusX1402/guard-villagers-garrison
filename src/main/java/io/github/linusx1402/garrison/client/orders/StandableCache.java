package io.github.linusx1402.garrison.client.orders;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.rules.Footing;
import it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Which blocks a guard could stand on, per section column: a 16-bit mask of standable spot heights for every
 * {@code (x, sectionY, z)} near the player, filled on the client tick with a time budget and refreshed on a rolling
 * schedule. The renderer only reads this cache, never the level. The test is {@link Footing#standable}, the same rule as
 * the server. Client main thread only.
 */
public final class StandableCache {
    public static final StandableCache INSTANCE = new StandableCache();

    public static final int MAX_COLUMNS_PER_TICK = 4096;
    public static final long BUDGET_NANOS = 2_000_000L;
    public static final int REFRESH_TICKS = 100;
    public static final int MAX_ENTRIES = 200_000;
    /** An area whose columns are all fresh is not looked at again for this long. */
    private static final int PASS_INTERVAL = 20;
    private static final Logger LOG = LogUtils.getLogger();

    /** {@code OK}: every wanted column was scanned. */
    public enum Status { OK, INCOMPLETE, TOO_MANY }

    /** Value = (scan tick << 16) | mask; missing = -1. */
    private final Long2LongOpenHashMap map = new Long2LongOpenHashMap();
    /** Per section column, 16 nibbles (spot i = bits 4i..4i+3): height of the spot block's own top in sixteenths. Missing = all 0. */
    private final Long2LongOpenHashMap lifts = new Long2LongOpenHashMap();
    private final long[] liftOut = new long[1];
    private final Map<Area, Long> passed = new HashMap<>();
    private @Nullable ClientLevel level;
    private long generation;
    private double playerX;
    private double playerZ;
    private long lastNanos;
    private int lastColumns;
    private long maxNanos;

    private StandableCache() {
        map.defaultReturnValue(-1L);
    }

    /** Bumps whenever a scan changed a mask, so cached geometry knows when to rebuild. */
    public long generation() {
        return generation;
    }

    public int size() {
        return map.size();
    }

    public long lastScanNanos() {
        return lastNanos;
    }

    public int lastScanColumns() {
        return lastColumns;
    }

    public long worstScanNanos() {
        return maxNanos;
    }

    public void clear() {
        map.clear();
        lifts.clear();
        passed.clear();
        level = null;
        generation++;
    }

    // ---- scanning --------------------------------------------------------------------------------------------

    /**
     * Scans missing and stale columns of {@code areas}, in the given order (candidate, active territory, the rest),
     * until the budget is spent.
     */
    public void tick(ClientLevel lvl, double px, double pz, long now, List<Area> areas) {
        if (lvl != level) {
            map.clear();
            lifts.clear();
            passed.clear();
            level = lvl;
            generation++;
        }
        playerX = px;
        playerZ = pz;
        passed.keySet().retainAll(new HashSet<>(areas));
        long start = System.nanoTime();
        int columns = 0;
        outer:
        for (Area area : areas) {
            Long done = passed.get(area);
            if (done != null && now - done < PASS_INTERVAL) continue;
            Walk walk = new Walk(lvl, area);
            while (walk.next()) {
                long v = map.get(walk.key);
                if (v >= 0 && now - (v >>> 16) < REFRESH_TICKS) continue;
                if (columns >= MAX_COLUMNS_PER_TICK || System.nanoTime() - start > BUDGET_NANOS) break outer;
                liftOut[0] = 0L;
                int mask = scanColumn(lvl, walk.x, walk.sy, walk.z, liftOut);
                columns++;
                if (v < 0 || (v & 0xFFFF) != mask || lifts.get(walk.key) != liftOut[0]) generation++;
                if (liftOut[0] != 0L) lifts.put(walk.key, liftOut[0]);
                else lifts.remove(walk.key);
                map.put(walk.key, (now << 16) | mask);
            }
            passed.put(area, now);
        }
        lastNanos = System.nanoTime() - start;
        lastColumns = columns;
        maxNanos = Math.max(maxNanos, lastNanos);
        if (columns > 0 && LOG.isDebugEnabled()) {
            LOG.debug("[orderspreview] scanned {} section columns in {} us ({} cached)", columns, lastNanos / 1000, map.size());
        }
        if (map.size() > MAX_ENTRIES) evict(now);
    }

    private void evict(long now) {
        map.long2LongEntrySet().removeIf(e -> now - (e.getLongValue() >>> 16) >= REFRESH_TICKS);
        if (map.size() > MAX_ENTRIES) map.clear();
        lifts.keySet().removeIf(k -> !map.containsKey(k));
        passed.clear();
        generation++;
    }

    /** Mask of standable spots (bit i = spot at {@code sectionY * 16 + i}) in the section above column (x, z). */
    public static int scanColumn(LevelReader level, int x, int sy, int z) {
        return scanColumn(level, x, sy, z, new long[1]);
    }

    /** As above; {@code liftOut[0]} receives the 16 lift nibbles of the standable spots (see {@link #lift}). */
    public static int scanColumn(LevelReader level, int x, int sy, int z, long[] liftOut) {
        int baseY = sy << 4;
        ChunkAccess chunk = level.getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (chunk == null) return 0;
        int index = level.getSectionIndexFromSectionY(sy);
        if (index < 0 || index >= chunk.getSectionsCount()) return 0;
        LevelChunkSection section = chunk.getSection(index);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int mask = 0;
        if (section.hasOnlyAir()) {
            // Only the bottom spot can have a floor, and only when the section below holds something.
            int belowIndex = index - 1;
            if (belowIndex < 0 || chunk.getSection(belowIndex).hasOnlyAir()) return 0;
            if (!Footing.standable(level, pos.set(x, baseY, z))) return 0;
            liftOut[0] = lift(level, pos);
            return 1;
        }
        for (int i = 0; i < 16; i++) {
            if (Footing.standable(level, pos.set(x, baseY + i, z))) {
                mask |= 1 << i;
                liftOut[0] |= (long) lift(level, pos) << (4 * i);
            }
        }
        return mask;
    }

    /** Height of the top of the block at {@code pos} itself in sixteenths (0..15), e.g. 2 for one snow layer. */
    public static int lift(LevelReader level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return 0;
        if (state.getBlock() instanceof SnowLayerBlock) return liftSixteenths(true, state.getValue(SnowLayerBlock.LAYERS), 0);
        VoxelShape shape = state.getCollisionShape(level, pos);
        return liftSixteenths(false, 0, shape.isEmpty() ? 0 : shape.max(net.minecraft.core.Direction.Axis.Y));
    }

    /** Pure lift rule: snow is {@code layers * 2/16}; other blocks use the top of their collision shape (0 when none). */
    public static int liftSixteenths(boolean snow, int layers, double collisionTop) {
        int v = snow ? layers * 2 : (int) Math.round(collisionTop * 16);
        return Math.max(0, Math.min(15, v));
    }

    /** Lift in sixteenths of the standable cell {@code cell} (a {@link CellOutline#key}), 0 when unknown. */
    public int liftOf(long cell) {
        int y = BlockPos.getY(cell);
        long nibbles = lifts.get(BlockPos.asLong(BlockPos.getX(cell), y >> 4, BlockPos.getZ(cell)));
        return (int) ((nibbles >>> (4 * (y & 15))) & 15L);
    }

    // ---- reading ---------------------------------------------------------------------------------------------

    /**
     * Adds every standable cell of {@code area} that the cache knows to {@code out}. Returns INCOMPLETE when a wanted
     * column has not been scanned yet (what is known is still added), TOO_MANY when {@code out} grew past {@code limit}.
     */
    public Status cells(Area area, LongSet out, int limit) {
        ClientLevel lvl = level;
        if (lvl == null) return Status.INCOMPLETE;
        Status status = Status.OK;
        Walk walk = new Walk(lvl, area);
        while (walk.next()) {
            long v = map.get(walk.key);
            if (v < 0) {
                status = Status.INCOMPLETE;
                continue;
            }
            int mask = (int) (v & 0xFFFF);
            if (mask == 0) continue;
            int baseY = walk.sy << 4;
            for (int i = 0; i < 16; i++) {
                if ((mask & (1 << i)) == 0) continue;
                int y = baseY + i;
                if (area.contains(walk.x, y, walk.z) || area.contains(walk.x, y - 1, walk.z)) {
                    out.add(CellOutline.key(walk.x, y, walk.z));
                    if (out.size() > limit) return Status.TOO_MANY;
                }
            }
        }
        return status;
    }

    /**
     * Walks the wanted section columns of an area: inside its footprint, within draw distance of the player and in a
     * loaded chunk. Spots of an area lie between minY and maxY + 1 (the block above the top counts, see Standable cells).
     */
    private final class Walk {
        final ClientLevel lvl;
        final Area area;
        final int x0, x1, z0, z1, sy0, sy1, minY;
        final Long2BooleanOpenHashMap loaded = new Long2BooleanOpenHashMap();
        final double reach = PreviewBuilder.DRAW_DISTANCE * PreviewBuilder.DRAW_DISTANCE;
        int x, z, sy;
        long key;
        private int curX, curZ, curSy;

        Walk(ClientLevel lvl, Area area) {
            this.lvl = lvl;
            this.area = area;
            int[] b = area.bounds();
            x0 = Math.max(b[0], (int) Math.floor(playerX - PreviewBuilder.DRAW_DISTANCE));
            x1 = Math.min(b[3], (int) Math.floor(playerX + PreviewBuilder.DRAW_DISTANCE));
            z0 = Math.max(b[2], (int) Math.floor(playerZ - PreviewBuilder.DRAW_DISTANCE));
            z1 = Math.min(b[5], (int) Math.floor(playerZ + PreviewBuilder.DRAW_DISTANCE));
            minY = b[1];
            int lo = Math.max(b[1], lvl.getMinY());
            int hi = Math.min(b[4] + 1, lvl.getMaxY());
            sy0 = SectionPos.blockToSectionCoord(lo);
            sy1 = SectionPos.blockToSectionCoord(hi);
            curX = x0;
            curZ = z0 - 1;
            curSy = sy1;
        }

        boolean next() {
            while (true) {
                if (curSy < sy1) {
                    curSy++;
                    x = curX;
                    z = curZ;
                    sy = curSy;
                    key = BlockPos.asLong(x, sy, z);
                    return true;
                }
                curZ++;
                if (curZ > z1) {
                    curZ = z0;
                    curX++;
                }
                if (curX > x1) return false;
                if (columnWanted(curX, curZ)) curSy = sy0 - 1;
            }
        }

        private boolean columnWanted(int cx, int cz) {
            double dx = cx + 0.5 - playerX;
            double dz = cz + 0.5 - playerZ;
            if (dx * dx + dz * dz > reach) return false;
            if (!area.contains(cx, minY, cz)) return false;
            long chunk = (((long) (cx >> 4)) << 32) | ((cz >> 4) & 0xFFFFFFFFL);
            if (!loaded.containsKey(chunk)) {
                loaded.put(chunk, lvl.getChunkSource().hasChunk(cx >> 4, cz >> 4));
            }
            return loaded.get(chunk);
        }
    }
}
