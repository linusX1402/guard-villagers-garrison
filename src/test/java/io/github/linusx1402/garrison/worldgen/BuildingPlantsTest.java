package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The plant rule of {@link BuildingPlants}. Flowers and saplings go by block tags, which the GameTest covers. */
class BuildingPlantsTest {
    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void grassesAndBushesArePlants() {
        for (var block : new net.minecraft.world.level.block.Block[] {Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.LARGE_FERN,
                Blocks.DEAD_BUSH, Blocks.BUSH, Blocks.SWEET_BERRY_BUSH, Blocks.SHORT_DRY_GRASS, Blocks.TALL_DRY_GRASS, Blocks.LEAF_LITTER, Blocks.FIREFLY_BUSH, Blocks.BROWN_MUSHROOM, Blocks.RED_MUSHROOM}) {
            assertTrue(BuildingPlants.isPlant(block.defaultBlockState()), block.toString());
        }
    }

    @Test
    void terrainSnowAndBuildingBlocksAreNot() {
        for (var block : new net.minecraft.world.level.block.Block[] {Blocks.GRASS_BLOCK, Blocks.DIRT, Blocks.STONE, Blocks.SNOW,
                Blocks.OAK_PLANKS, Blocks.AIR, Blocks.OAK_LEAVES, Blocks.WATER}) {
            assertFalse(BuildingPlants.isPlant(block.defaultBlockState()), block.toString());
        }
    }

    @Test
    void onlyAirAndMarkersAreEmptyCells() {
        assertTrue(BuildingPlants.isEmptyCell(Blocks.AIR.defaultBlockState()));
        assertTrue(BuildingPlants.isEmptyCell(Blocks.CAVE_AIR.defaultBlockState()));
        assertTrue(BuildingPlants.isEmptyCell(Blocks.STRUCTURE_BLOCK.defaultBlockState()));
        assertFalse(BuildingPlants.isEmptyCell(Blocks.OAK_PLANKS.defaultBlockState()));
        assertFalse(BuildingPlants.isEmptyCell(Blocks.SHORT_GRASS.defaultBlockState()));
    }

    @Test
    void tallPlantsFindTheirOtherHalf() {
        BlockPos pos = new BlockPos(3, 70, 4);
        BlockState lower = Blocks.TALL_GRASS.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER);
        BlockState upper = lower.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
        assertEquals(pos.above(), BuildingPlants.otherHalf(lower, pos));
        assertEquals(pos.below(), BuildingPlants.otherHalf(upper, pos));
        assertNull(BuildingPlants.otherHalf(Blocks.SHORT_GRASS.defaultBlockState(), pos));
    }
}
