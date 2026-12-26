package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.Footing;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.entity.EntitySpawnReason;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;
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
        Identifier spots = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "footing_replaceable_spots");
        var spotsEnv = event.registerEnvironment(spots);
        event.registerTest(spots, new GarrisonGameTests.LambdaTest(
                new TestData<>(spotsEnv, Identifier.withDefaultNamespace("empty"), 20_400, 1, true), FootingGameTests::replaceableSpots));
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

    private static void replaceableSpots(GameTestHelper helper) {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState stone = Blocks.STONE.defaultBlockState();
        // Row of columns along x, each: stone floor at y 1, the case from y 2 on.
        BlockPos[] floors = new BlockPos[8];
        for (int i = 0; i < floors.length; i++) {
            floors[i] = new BlockPos(i * 2, 1, 4);
            helper.setBlock(floors[i], stone);
            helper.setBlock(floors[i].above(), air);
            helper.setBlock(floors[i].above(2), air);
            helper.setBlock(floors[i].above(3), air);
        }
        helper.setBlock(floors[0].above(), Blocks.SNOW.defaultBlockState());
        helper.setBlock(floors[1].above(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3));
        helper.setBlock(floors[2].above(), Blocks.SHORT_GRASS.defaultBlockState());
        // placeAt without neighbour updates: setBlock of one half alone would be broken by the plant's own update.
        BlockPos tall = helper.absolutePos(floors[3].above());
        // Flag 16 skips shape updates: a half placed alone would otherwise break itself or its partner.
        helper.getLevel().setBlock(tall, Blocks.TALL_GRASS.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER), 18);
        helper.getLevel().setBlock(tall.above(), Blocks.TALL_GRASS.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 18);
        helper.setBlock(floors[4].above(), Blocks.POPPY.defaultBlockState());
        helper.setBlock(floors[5].above(), Blocks.MOSS_CARPET.defaultBlockState());
        helper.setBlock(floors[6].above(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3));
        helper.setBlock(floors[6].above(3), stone); // two above the snow is blocked: no room on a raised footing
        // floors[7]: plain stone, aimed at directly

        var level = helper.getLevel();
        for (int i : new int[] {0, 1, 2, 4, 5}) {
            BlockPos block = helper.absolutePos(floors[i].above());
            helper.assertTrue(Footing.spotFor(level, block).equals(block), "case " + i + ": the replaceable block itself is the spot");
            helper.assertTrue(Footing.check(level, block).isEmpty(), "case " + i + ": standable, got " + Footing.check(level, block));
            helper.assertTrue(Footing.spotFor(level, block.below()).equals(block), "case " + i + ": aiming at the floor means the block above");
        }
        BlockPos lower = helper.absolutePos(floors[3].above());
        helper.assertTrue(Footing.spotFor(level, lower).equals(lower), "tall grass, lower half");
        helper.assertTrue(Footing.spotFor(level, lower.above()).equals(lower), "tall grass, upper half means the lower one");
        helper.assertTrue(Footing.check(level, lower).isEmpty(), "tall grass spot standable");
        helper.assertTrue(Footing.lowerHalf(level, lower.above()).equals(lower) && Footing.lowerHalf(level, lower).equals(lower), "lowerHalf maps the upper half of tall grass to the lower one, for finding a stored point");
        BlockPos floor7 = helper.absolutePos(floors[7]);
        helper.assertTrue(Footing.spotFor(level, floor7).equals(floor7.above()), "stone: the block above");
        BlockPos snow3Blocked = helper.absolutePos(floors[6].above());
        helper.assertTrue(Footing.check(level, snow3Blocked).equals(Optional.of("no_headroom")), "no room two above 3 layers of snow");

        // The server takes a post on snow and a patrol point-style spot without a floor/headroom refusal.
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        BlockPos snow = helper.absolutePos(floors[1].above());
        player.setPos(snow.getX() + 0.5, snow.getY(), snow.getZ() + 0.5);
        GarrisonData data = GarrisonData.get(level.getServer());
        data.updateStanding(player.getUUID(), s -> s.withCommander(true));
        Settlement settlement = data.registerSettlement(SettlementKind.BOARD, level.dimension(), snow);
        Territory territory = Territory.create(UUID.randomUUID(), "Snow", settlement.id(), player.getUUID());
        data.putTerritory(territory);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        var added = TerritoryService.addPost(player, territory.id(), snow, "");
        helper.assertTrue(added.success(), "server accepts a post on 3 layers of snow: " + added.refusal());
        BlockPos grass = helper.absolutePos(floors[2].above());
        added = TerritoryService.addPost(player, territory.id(), grass, "");
        helper.assertTrue(added.success(), "server accepts a post in grass: " + added.refusal());
        added = TerritoryService.addPost(player, territory.id(), snow3Blocked, "");
        helper.assertTrue(!added.success(), "server refuses a spot without headroom");

        // Guards walk to a post on snow and one in grass and count as arrived. They do so in an own force-loaded area: chunk forcing
        // is a plain on/off flag, so relying on neighbouring tests to keep the test spot ticking is flaky.
        TickingArea area = new TickingArea(helper);
        Guard[] guards = new Guard[2];
        Post[] posts = new Post[2];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(area.ready()), "chunks tick"))
                .thenExecute(() -> {
                    BlockPos origin = area.centre;
                    for (int x = 0; x <= 7; x++) {
                        for (int z = 0; z <= 3; z++) {
                            level.setBlockAndUpdate(origin.offset(x, -1, z), stone);
                            for (int y = 0; y <= 3; y++) level.setBlockAndUpdate(origin.offset(x, y, z), air);
                        }
                    }
                    BlockPos snowPos = origin.offset(1, 0, 1);
                    BlockPos grassPos = origin.offset(5, 0, 1);
                    level.setBlockAndUpdate(snowPos, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3));
                    level.setBlockAndUpdate(grassPos, Blocks.SHORT_GRASS.defaultBlockState());
                    posts[0] = new Post(UUID.randomUUID(), snowPos);
                    posts[1] = new Post(UUID.randomUUID(), grassPos);
                    Settlement arenaSettlement = data.registerSettlement(SettlementKind.BOARD, level.dimension(), origin);
                    Territory arenaTerritory = Territory.create(UUID.randomUUID(), "Walk", arenaSettlement.id(), player.getUUID())
                            .withPosts(List.of(posts));
                    data.putTerritory(arenaTerritory);
                    for (int i = 0; i < 2; i++) {
                        guards[i] = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
                        BlockPos start = origin.offset(1 + 4 * i, 0, 2);
                        guards[i].setPos(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
                        guards[i].setPersistenceRequired();
                        guards[i].setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withRole(GuardRole.POST)
                                .withTerritoryId(Optional.of(arenaTerritory.id())).withPostId(Optional.of(posts[i].id())));
                        level.addFreshEntity(guards[i]);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(guards[0].blockPosition().equals(posts[0].pos()) && guards[1].blockPosition().equals(posts[1].pos()),
                        "guards reach the snow and grass posts: snow guard at " + guards[0].blockPosition() + " want " + posts[0].pos()
                                + ", grass guard at " + guards[1].blockPosition() + " want " + posts[1].pos()))
                .thenExecute(() -> {
                    guards[0].discard();
                    guards[1].discard();
                    area.release();
                    helper.succeed();
                });
    }
}
