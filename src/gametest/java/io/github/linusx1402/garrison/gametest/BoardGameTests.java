package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** S07: board placement joins settlements; orders scroll component. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class BoardGameTests {
    private BoardGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "boards_join_or_split", BoardGameTests::boardsJoinOrSplit);
        register(event, "orders_component", BoardGameTests::ordersComponent);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 40, 1, true), body));
    }

    private static void place(GameTestHelper helper, BlockPos pos) {
        BlockState state = ModBlocks.GARRISON_BOARD.get().defaultBlockState();
        ModBlocks.GARRISON_BOARD.get().setPlacedBy(helper.getLevel(), pos, state, null,
                new ItemStack(ModItems.GARRISON_BOARD.get()));
    }

    private static void boardsJoinOrSplit(GameTestHelper helper) {
        var level = helper.getLevel();
        GarrisonData data = GarrisonData.get(level.getServer());
        // Far from anything other tests register.
        BlockPos a = new BlockPos(2_000_000, 64, 2_000_000);
        long before = data.settlements().size();

        place(helper, a);
        place(helper, a.east(20));
        helper.assertTrue(data.settlements().size() == before + 1, "two boards 20 blocks apart are one settlement");
        helper.assertTrue(data.settlementAt(level.dimension(), a.east(20)).orElseThrow().kind() == SettlementKind.BOARD,
                "board founds a BOARD settlement");

        data.registerSettlement(SettlementKind.BOARD, level.dimension(), a.east(200));
        helper.assertTrue(data.settlements().size() == before + 2, "a board 200 blocks away is a second settlement");
        helper.succeed();
    }

    private static void ordersComponent(GameTestHelper helper) {
        ItemStack orders = new ItemStack(ModItems.BATON.get());
        helper.assertTrue(orders.getMaxStackSize() == 1, "orders scroll stacks to 1");
        UUID id = UUID.randomUUID();
        orders.set(ModDataComponents.ACTIVE_TERRITORY.get(), id);
        helper.assertTrue(id.equals(orders.get(ModDataComponents.ACTIVE_TERRITORY.get())), "active_territory stored");
        helper.succeed();
    }
}
