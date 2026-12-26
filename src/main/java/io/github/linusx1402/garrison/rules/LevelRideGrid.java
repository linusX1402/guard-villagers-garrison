package io.github.linusx1402.garrison.rules;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Adapts a level to {@link Rideable.Grid}. Never loads chunks: an unloaded cell reads as UNLOADED. */
public final class LevelRideGrid implements Rideable.Grid {
    /** Collision up to this high (2/16 of a block) at the feet counts as air. */
    private static final double LOW_COLLISION = 2.0 / 16.0;

    private final LevelReader level;

    /** Whether the chunk of {@code pos} is ready to read without waiting for a load. Never loads or generates anything. */
    public static boolean isReady(LevelReader level, BlockPos pos) {
        return readyChunk(level, pos) != null || (!(level instanceof ServerLevel) && level.hasChunkAt(pos));
    }

    /** The chunk of {@code pos} when it is ready on a server level, else null. */
    private static LevelChunk readyChunk(LevelReader level, BlockPos pos) {
        if (level instanceof ServerLevel server) {
            return server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        }
        return null;
    }

    public LevelRideGrid(LevelReader level) {
        this.level = level;
    }

    @Override
    public Rideable.Kind kind(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!level.hasChunkAt(pos)) return Rideable.Kind.UNLOADED;
        BlockState state = level.getBlockState(pos);
        Block block = state.getBlock();
        if (block instanceof LadderBlock || block instanceof VineBlock || block instanceof ScaffoldingBlock) {
            return Rideable.Kind.LADDER;
        }
        if (block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock) {
            return Rideable.Kind.DOOR;
        }
        boolean noCollision = state.getCollisionShape(level, pos).isEmpty();
        if (!state.getFluidState().isEmpty() && noCollision) {
            return state.getFluidState().is(FluidTags.WATER) ? Rideable.Kind.WATER : Rideable.Kind.SOLID;
        }
        if (noCollision) return Rideable.Kind.AIR;
        // Carpet, one layer of snow: a horse walks over collision this low.
        if (state.getCollisionShape(level, pos).max(Direction.Axis.Y) <= LOW_COLLISION && state.getFluidState().isEmpty()) {
            return Rideable.Kind.AIR;
        }
        if (block instanceof FenceBlock || block instanceof WallBlock) return Rideable.Kind.FENCE;
        return Footing.isFloor(level, pos) && state.getFluidState().isEmpty() ? Rideable.Kind.FLOOR : Rideable.Kind.SOLID;
    }
}
