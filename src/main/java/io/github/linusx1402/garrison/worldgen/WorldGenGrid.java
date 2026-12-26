package io.github.linusx1402.garrison.worldgen;

import io.github.linusx1402.garrison.rules.Rideable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Adapts a level during world generation to {@link Rideable.Grid} for {@code rules.MountedSpawnSpot}. Reads only blocks
 * inside the chunk box: everything else is {@link Rideable.Kind#UNLOADED}, so a worldgen thread never touches another
 * chunk. The footing test is the one of {@code GuardSpawns}: collision top between 0.5 and 1.0 and no fluid.
 * A free cell with anything but leaves somewhere above it counts as {@link Rideable.Kind#SOLID}.
 */
public final class WorldGenGrid implements Rideable.Grid {
    private final WorldGenLevel level;
    private final BoundingBox chunkBox;

    public WorldGenGrid(WorldGenLevel level, BoundingBox chunkBox) {
        this.level = level;
        this.chunkBox = chunkBox;
    }

    @Override
    public Rideable.Kind kind(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!chunkBox.isInside(pos)) return Rideable.Kind.UNLOADED;
        BlockState state = level.getBlockState(pos);
        // By block first: an open door or gate has no collision a horse could be spawned into safely.
        if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock
                || state.getBlock() instanceof FenceGateBlock) {
            return Rideable.Kind.DOOR;
        }
        if (state.getBlock() instanceof FenceBlock || state.getBlock() instanceof WallBlock) return Rideable.Kind.FENCE;
        if (!state.getFluidState().isEmpty()) return Rideable.Kind.WATER;
        // Hurts or traps a horse that is spawned in or on it, whatever its collision shape is.
        if (state.getBlock() instanceof SweetBerryBushBlock || state.getBlock() instanceof BaseFireBlock
                || state.getBlock() instanceof PowderSnowBlock || state.getBlock() instanceof CactusBlock) {
            return Rideable.Kind.SOLID;
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) {
            // Under a roof is indoors: not a place to put a horse. The heightmap is kept up to date while pieces are placed.
            boolean roofed = y < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            return roofed ? Rideable.Kind.SOLID : Rideable.Kind.AIR;
        }
        double top = shape.max(Direction.Axis.Y);
        return top >= 0.5 && top <= 1.0 ? Rideable.Kind.FLOOR : Rideable.Kind.SOLID;
    }
}
