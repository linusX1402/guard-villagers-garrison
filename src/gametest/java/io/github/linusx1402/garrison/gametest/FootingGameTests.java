package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.Footing;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** Footing: which floor blocks a post or patrol point may stand on. */
// Dedicated-server dist only: see ModelGameTests.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class FootingGameTests {
    private FootingGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "footing_floor_rule");
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 40, 1, true), FootingGameTests::floorRule));
    }

    private static void floorRule(GameTestHelper helper) {
        BlockState bottomStairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.HALF, Half.BOTTOM);
        BlockState topStairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.HALF, Half.TOP);
        BlockState fullSnow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 8);
        BlockState[] accepted = {Blocks.STONE.defaultBlockState(), Blocks.SOUL_SAND.defaultBlockState(), Blocks.DIRT_PATH.defaultBlockState(),
                Blocks.FARMLAND.defaultBlockState(), Blocks.MUD.defaultBlockState(), Blocks.HONEY_BLOCK.defaultBlockState(),
                bottomStairs, topStairs, fullSnow, Blocks.GRASS_BLOCK.defaultBlockState()};
        BlockState[] refused = {Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.BOTTOM),
                Blocks.MOSS_CARPET.defaultBlockState(), Blocks.OAK_FENCE.defaultBlockState(), Blocks.AIR.defaultBlockState()};

        // One column per case, two blocks apart; the floor is at y 1 and the spot at y 2 of the test area.
        int x = 0;
        for (BlockState floor : accepted) {
            BlockPos spot = column(helper, x++, floor, Blocks.AIR.defaultBlockState());
            Optional<String> result = Footing.check(helper.getLevel(), spot);
            helper.assertTrue(result.isEmpty(), floor + " should be accepted but got " + result);
        }
        for (BlockState floor : refused) {
            BlockPos spot = column(helper, x++, floor, Blocks.AIR.defaultBlockState());
            Optional<String> result = Footing.check(helper.getLevel(), spot);
            helper.assertTrue(result.equals(Optional.of("no_floor")), floor + " should be no_floor but got " + result);
        }
        BlockPos blocked = column(helper, x, Blocks.STONE.defaultBlockState(), Blocks.OAK_SLAB.defaultBlockState());
        Optional<String> headroom = Footing.check(helper.getLevel(), blocked);
        helper.assertTrue(headroom.equals(Optional.of("no_headroom")), "a slab in the spot should be no_headroom but got " + headroom);
        helper.succeed();
    }

    /** Builds floor at y 1 and `inSpot` at y 2 in column x; returns the absolute spot position. */
    private static BlockPos column(GameTestHelper helper, int x, BlockState floor, BlockState inSpot) {
        BlockPos floorPos = new BlockPos(x * 2, 1, 0);
        helper.setBlock(floorPos, floor);
        helper.setBlock(floorPos.above(), inSpot);
        helper.setBlock(floorPos.above(2), Blocks.AIR.defaultBlockState());
        return helper.absolutePos(floorPos.above());
    }
}
