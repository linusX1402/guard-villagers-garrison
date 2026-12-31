package io.github.linusx1402.garrison.gametest;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * A chunk square far from the test grid and from every other test, forced for this test alone. {@code setChunkForced} is a plain
 * on/off flag per chunk, so forcing chunks next to other tests lets their release stop this test's entities from ticking.
 */
final class TickingArea {
    private static final AtomicInteger COUNTER = new AtomicInteger();
    /** A column of its own: GameTestArena puts one arena per test along x 0 (z 1000 + 400n), however many tests there are. */
    private static final int BASE_X = 500_000;
    private static final int CHUNKS = 2;

    final ServerLevel level;
    final BlockPos centre;

    TickingArea(GameTestHelper helper) {
        this.level = helper.getLevel();
        BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(BASE_X, 0, 400 * COUNTER.getAndIncrement());
        // Same height as the test spot: the terrain there may not be generated yet, so a heightmap lookup is unreliable.
        this.centre = corner;
        force(true);
    }

    private void force(boolean forced) {
        int cx = centre.getX() >> 4;
        int cz = centre.getZ() >> 4;
        for (int x = -CHUNKS; x <= CHUNKS; x++) {
            for (int z = -CHUNKS; z <= CHUNKS; z++) level.setChunkForced(cx + x, cz + z, forced);
        }
    }

    /** True once entities tick in the middle and near the corners of the square. */
    boolean ready() {
        int r = CHUNKS * 16 - 16;
        return level.isPositionEntityTicking(centre) && level.isPositionEntityTicking(at(r, r)) && level.isPositionEntityTicking(at(-r, -r))
                && level.isPositionEntityTicking(at(r, -r)) && level.isPositionEntityTicking(at(-r, r));
    }

    /**
     * For every wait on chunks: passes {@code ready} on and gives the loader a moment while it is false. The test server
     * ticks as fast as it can while chunks load in real time, so on a slow machine a wait of 20 000 ticks ran out after seconds.
     */
    static boolean loaded(boolean ready) {
        if (!ready) java.util.concurrent.locks.LockSupport.parkNanos(1_000_000);
        return ready;
    }

    BlockPos at(int x, int z) {
        return centre.offset(x, 0, z);
    }

    /** A stone floor one block below the centre, 9x9, so nothing falls through the unbuilt area. */
    void floor() {
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) level.setBlockAndUpdate(centre.offset(x, -1, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        }
    }

    /** Also removes every mob and item left in the area: a persistent one would be loaded again with its chunks. */
    void release() {
        int r = CHUNKS * 16 + 16;
        AABB all = new AABB(centre).inflate(r, 32, r);
        for (Entity e : level.getEntities((Entity) null, all, e -> !(e instanceof Player))) e.discard();
        force(false);
    }
}
