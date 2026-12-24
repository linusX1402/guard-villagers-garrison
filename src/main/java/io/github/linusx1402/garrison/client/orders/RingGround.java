package io.github.linusx1402.garrison.client.orders;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Ground level per block column for the limit ring, so the fence stands on the terrain. A column is searched from the
 * player's own height: inside a block it climbs to the first free space, in the open it descends to the first floor,
 * so roofs, trees (leaves do not count) and caves give the ground nearest the player; a hill taller than the search
 * falls back to the surface heightmap. Results are cached per column for {@link #LIFETIME} ticks, so a frame costs
 * map lookups only. Unloaded columns answer NaN.
 */
final class RingGround implements PreviewBuilder.Ground {
    static final RingGround INSTANCE = new RingGround();

    static final long LIFETIME = 40;
    private static final int UP = 24;
    private static final int DOWN = 48;
    private static final int MAX_ENTRIES = 40_000;

    private final Long2DoubleOpenHashMap heights = new Long2DoubleOpenHashMap();
    private final Long2LongOpenHashMap stamps = new Long2LongOpenHashMap();
    private ClientLevel level;
    private int refY;
    private long now;

    private RingGround() {}

    /** Sets the level, the player's feet height and the clock for this frame; call before drawing a ring. */
    void prepare(ClientLevel lvl, int playerY, long gameTime) {
        if (lvl != level || heights.size() > MAX_ENTRIES) {
            heights.clear();
            stamps.clear();
            level = lvl;
        }
        refY = playerY;
        now = gameTime;
    }

    void reset() {
        heights.clear();
        stamps.clear();
        level = null;
    }

    @Override
    public double at(int x, int z) {
        if (level == null) return Double.NaN;
        long key = BlockPos.asLong(x, 0, z);
        long stamp = stamps.getOrDefault(key, Long.MIN_VALUE);
        if (stamp != Long.MIN_VALUE && now - stamp < LIFETIME && now >= stamp) return heights.get(key);
        double h = search(x, z);
        heights.put(key, h);
        stamps.put(key, now);
        return h;
    }

    private double search(int x, int z) {
        if (level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false) == null) return Double.NaN;
        int min = level.getMinY();
        int max = level.getMaxY();
        int y0 = Math.clamp(refY, min, max);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, y0, z);
        if (ground(pos)) {
            for (int i = 1; i <= UP; i++) {
                pos.setY(y0 + i);
                if (pos.getY() > max) break;
                if (!ground(pos)) return pos.getY();
            }
            return surface(x, z);
        }
        for (int i = 1; i <= DOWN; i++) {
            pos.setY(y0 - i);
            if (pos.getY() < min) break;
            if (ground(pos)) return pos.getY() + 1.0;
        }
        return surface(x, z);
    }

    private double surface(int x, int z) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /** Something to stand on: water or a block with a collision shape that is not foliage. */
    private boolean ground(BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return false;
        if (!state.getFluidState().isEmpty()) return true;
        return !state.is(BlockTags.LEAVES) && !state.getCollisionShape(level, pos).isEmpty();
    }
}
