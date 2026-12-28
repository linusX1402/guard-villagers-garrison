package io.github.linusx1402.garrison.worldgen;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.slf4j.Logger;

/**
 * Clears grass, flowers and other plants that were in the footprint of a garrison building before it was placed. The
 * template placement skips the air cells of the template, so a plant standing in one of them would stay inside the
 * finished building. Only plants are removed: terrain, snow layers and everything else in an air cell stay, and cells
 * outside the template are not touched.
 *
 * <p>Plants that worldgen adds after the piece is placed (the vegetation step runs later) are not covered here.
 */
public final class BuildingPlants {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** No drops. UPDATE_KNOWN_SHAPE: on a live ServerLevel (/place, tests) a shape update would otherwise destroy the other half of a tall plant with a drop. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    private BuildingPlants() {}

    public static void afterPlace(Identifier template, StructureTemplateManager templates, WorldGenLevel level, BlockPos position,
            Rotation rotation, BoundingBox chunkBB) {
        if (BuildingDecor.building(template.getNamespace(), GarrisonMod.MOD_ID, template.getPath()).isEmpty()) return;
        try {
            TemplateBlocks.world(templates.getOrEmpty(template), position, rotation).forEach((pos, state) -> {
                if (!chunkBB.isInside(pos) || !isEmptyCell(state)) return;
                BlockState inWorld = level.getBlockState(pos);
                if (!isPlant(inWorld)) return;
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
                // a tall plant's other half may lie in a cell that is no air cell of the template; it would be left broken
                BlockPos other = otherHalf(inWorld, pos);
                if (other != null && chunkBB.isInside(other) && level.getBlockState(other).is(inWorld.getBlock())) {
                    level.setBlock(other, Blocks.AIR.defaultBlockState(), FLAGS);
                }
            });
        } catch (RuntimeException e) {
            // never break world generation over a plant
            LOGGER.error("Could not clear plants for {} at {}", template, position, e);
        }
    }

    /** A template cell the placement leaves alone: air, or a data marker block that becomes air. */
    static boolean isEmptyCell(BlockState templateState) {
        return templateState.isAir() || templateState.is(Blocks.STRUCTURE_BLOCK);
    }

    /** Vegetation that does not belong inside a building: grass, ferns, bushes, flowers, saplings, mushrooms. Snow stays. */
    static boolean isPlant(BlockState state) {
        return state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN)
                || state.is(Blocks.DEAD_BUSH) || state.is(Blocks.BUSH) || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.BROWN_MUSHROOM) || state.is(Blocks.RED_MUSHROOM)
                || state.is(Blocks.SHORT_DRY_GRASS) || state.is(Blocks.TALL_DRY_GRASS) || state.is(Blocks.LEAF_LITTER) || state.is(Blocks.FIREFLY_BUSH)
                || ((state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS)) && !state.is(BlockTags.LEAVES));
    }

    /** The position of the other half of a two-block-tall plant, or null if the state is not one. */
    static BlockPos otherHalf(BlockState state, BlockPos pos) {
        if (!state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) return null;
        return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
    }
}
