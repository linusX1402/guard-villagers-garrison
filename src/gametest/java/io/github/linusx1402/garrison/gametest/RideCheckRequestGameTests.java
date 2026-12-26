package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.MountedDutyCheck;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.RideBlockersPayload;
import io.github.linusx1402.garrison.network.RideCheckRequestPayload;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.registry.ModItems;
import io.github.linusx1402.garrison.rules.RideCheck;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** The "Check for riders" request (B3-2): access, who receives the cells, the cap, the rate limit. Nothing walks here. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RideCheckRequestGameTests {
    private static final int X0 = -2, X1 = 26, Z0 = -2, Z1 = 16;

    private RideCheckRequestGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "ride_request_without_access_sends_nothing", RideCheckRequestGameTests::noAccess);
        register(event, "ride_request_cells_only_to_the_requester", RideCheckRequestGameTests::onlyRequester);
        register(event, "ride_request_cells_capped", RideCheckRequestGameTests::capped);
        register(event, "ride_request_rate_limited", RideCheckRequestGameTests::rateLimited);
        register(event, "ride_request_meadow_over_cave_accepted", RideCheckRequestGameTests::meadowOverCave);
        register(event, "ride_request_one_area_judged_alone", RideCheckRequestGameTests::oneAreaAlone);
        register(event, "ride_request_board_access", RideCheckRequestGameTests::boardAccess);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 200, 1, true), body));
    }

    private static void fill(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) helper.setBlock(new BlockPos(x, y, z), block);
    }

    private static void arena(GameTestHelper helper) {
        MountedDutyCheck.clearCache();
        fill(helper, X0, 1, Z0, X1, 8, Z1, Blocks.AIR);
        fill(helper, X0, 0, Z0, X1, 0, Z1, Blocks.STONE);
    }

    private static GarrisonData data(GameTestHelper helper) {
        return GarrisonData.get(helper.getLevel().getServer());
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestHelper helper, boolean commander, boolean scroll) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        data(helper).updateStanding(player.getUUID(), s -> s.withCommander(commander));
        if (scroll) player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        return player;
    }

    private static Territory territory(GameTestHelper helper, ServerPlayer owner, List<AreaEntry> areas, List<PatrolRoute> routes) {
        Settlement s = data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(),
                helper.absolutePos(new BlockPos(0, 1, 0)), 1);
        Territory t = new Territory(UUID.randomUUID(), "T", s.id(), owner.getUUID(), areas, List.of(), routes);
        data(helper).putTerritory(t);
        return t;
    }

    private static List<CustomPacketPayload> listen(ServerPlayer player) {
        List<CustomPacketPayload> got = new ArrayList<>();
        GarrisonNetwork.intercept(player.getUUID(), got::add);
        return got;
    }

    private static List<RideBlockersPayload> cells(List<CustomPacketPayload> got) {
        return got.stream().filter(RideBlockersPayload.class::isInstance).map(RideBlockersPayload.class::cast).toList();
    }

    private static ActionResultPayload lastResult(List<CustomPacketPayload> got) {
        ActionResultPayload last = null;
        for (CustomPacketPayload p : got) if (p instanceof ActionResultPayload r) last = r;
        return last;
    }

    private static void ask(ServerPlayer player, UUID territory, Optional<UUID> shape) {
        ServerHandlers.onRideCheckRequest(player, new RideCheckRequestPayload(territory, shape, Optional.empty()));
    }

    private static AreaEntry rect(GameTestHelper helper, int x0, int z0, int x1, int z1) {
        BlockPos lo = helper.absolutePos(new BlockPos(x0, 1, z0));
        BlockPos hi = helper.absolutePos(new BlockPos(x1, 2, z1));
        return new AreaEntry(UUID.randomUUID(), new RectArea(lo.getX(), lo.getY(), lo.getZ(), hi.getX(), hi.getY(), hi.getZ()));
    }

    private static void noAccess(GameTestHelper helper) {
        arena(helper);
        fill(helper, 8, 1, 0, 24, 4, 14, Blocks.STONE);
        ServerPlayer owner = player(helper, true, true);
        Territory t = territory(helper, owner, List.of(), TestRoutes.of(List.of(helper.absolutePos(new BlockPos(2, 1, 5)), helper.absolutePos(new BlockPos(13, 5, 5)))));
        UUID routeId = t.routes().getFirst().id();

        ServerPlayer noScroll = player(helper, true, false);
        ServerPlayer noRank = player(helper, false, true);
        for (ServerPlayer stranger : List.of(noScroll, noRank)) {
            List<CustomPacketPayload> got = listen(stranger);
            ask(stranger, t.id(), Optional.of(routeId));
            ActionResultPayload r = lastResult(got);
            helper.assertTrue(r != null && !r.success(), "a request without access is refused");
            helper.assertTrue(cells(got).isEmpty(), "and nothing about the blockers is sent");
        }
        // An unknown territory and a camp of somebody else answer the same way.
        List<CustomPacketPayload> got = listen(owner);
        ask(owner, UUID.randomUUID(), Optional.empty());
        ask(owner, noScroll.getUUID(), Optional.empty());
        helper.assertTrue(cells(got).isEmpty(), "unknown ids send no cells");
        helper.assertTrue(lastResult(got) != null && !lastResult(got).success(), "unknown ids are refused");
        helper.succeed();
    }

    private static void onlyRequester(GameTestHelper helper) {
        arena(helper);
        fill(helper, 8, 1, Z0 + 1, X1 - 1, 4, Z1 - 1, Blocks.STONE);
        for (int y = 1; y <= 4; y++) {
            helper.setBlock(new BlockPos(7, y, 5), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }
        ServerPlayer owner = player(helper, true, true);
        ServerPlayer other = player(helper, true, true);
        List<CustomPacketPayload> otherGot = listen(other);
        Territory t = territory(helper, owner, List.of(),
                TestRoutes.of(List.of(helper.absolutePos(new BlockPos(2, 1, 5)), helper.absolutePos(new BlockPos(13, 5, 5)))));
        UUID routeId = t.routes().getFirst().id();
        List<CustomPacketPayload> got = listen(owner);
        ask(owner, t.id(), Optional.of(routeId));
        List<RideBlockersPayload> sent = cells(got);
        helper.assertTrue(lastResult(got) != null && !lastResult(got).success(), "the ladder leg is refused");
        helper.assertTrue(sent.size() == 1 && sent.getFirst().territory().equals(t.id()) && sent.getFirst().shape().equals(routeId),
                "the requester gets one payload for the route, got " + sent.size());
        helper.assertTrue(sent.getFirst().cells().stream().anyMatch(c -> c.reason() == Rideable.Reason.LADDER), "with the ladder cell");
        helper.assertTrue(otherGot.isEmpty(), "nobody else receives anything");

        // Fixed: ok, and an empty payload clears the old highlight.
        for (int x = 4; x <= 7; x++) fill(helper, x, 1, 9, x, x - 3, 10, Blocks.STONE);
        MountedDutyCheck.clearCache();
        got.clear();
        ask(owner, t.id(), Optional.of(routeId));
        helper.assertTrue(lastResult(got) != null && lastResult(got).success(), "a ramp aside makes it ok");
        helper.assertTrue(cells(got).size() == 1 && cells(got).getFirst().cells().isEmpty(), "after ok an empty payload follows");
        helper.assertTrue(otherGot.isEmpty(), "still nothing for the others");
        helper.succeed();
    }

    private static AreaEntry tall(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1) {
        BlockPos lo = helper.absolutePos(new BlockPos(x0, y0, z0));
        BlockPos hi = helper.absolutePos(new BlockPos(x1, y1, z1));
        return new AreaEntry(UUID.randomUUID(), new RectArea(lo.getX(), lo.getY(), lo.getZ(), hi.getX(), hi.getY(), hi.getZ()));
    }

    private static boolean accepted(List<CustomPacketPayload> got) {
        return lastResult(got) != null && lastResult(got).success();
    }

    /** S6: open ground over a low cave inside the area: the surface is judged too, and a rideable surface is enough. */
    private static void meadowOverCave(GameTestHelper helper) {
        arena(helper);
        fill(helper, X0, 3, Z0, X1, 5, Z1, Blocks.STONE); // roof of the cave (y 1-2 air over the floor at y 0) and the ground above
        ServerPlayer owner = player(helper, true, true);
        Territory t = territory(helper, owner, List.of(tall(helper, 0, 1, 0, 10, 8, 10)), List.of());
        List<CustomPacketPayload> got = listen(owner);
        ask(owner, t.id(), Optional.empty());
        helper.assertTrue(accepted(got), "a meadow over a cave is accepted, got " + lastResult(got));
        helper.succeed();
    }

    /** S8: a request for one area judges only that area. */
    private static void oneAreaAlone(GameTestHelper helper) {
        arena(helper);
        fill(helper, 12, 3, 0, 24, 3, 14, Blocks.STONE); // area B is a mine: a low roof
        ServerPlayer owner = player(helper, true, true);
        AreaEntry meadow = rect(helper, 0, 0, 8, 8);
        AreaEntry mine = rect(helper, 12, 0, 24, 14);
        Territory t = territory(helper, owner, List.of(meadow, mine), List.of());
        List<CustomPacketPayload> got = listen(owner);
        ask(owner, t.id(), Optional.of(meadow.id()));
        helper.assertTrue(accepted(got), "the meadow alone is accepted, got " + lastResult(got));
        got.clear();
        ask(owner, t.id(), Optional.of(mine.id()));
        helper.assertTrue(lastResult(got) != null && !lastResult(got).success(), "the mine alone is refused");
        helper.assertTrue(cells(got).size() == 1 && cells(got).getFirst().shape().equals(mine.id()), "with the cells under its own shape");
        helper.succeed();
    }

    /** The board request: from the territory's own board it is accepted without a scroll, from a foreign settlement's board refused. */
    private static void boardAccess(GameTestHelper helper) {
        arena(helper);
        ServerPlayer owner = player(helper, false, false);
        Territory t = territory(helper, owner, List.of(rect(helper, 0, 0, 10, 10)), List.of());
        BlockPos own = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos foreign = helper.absolutePos(new BlockPos(20, 1, 12));
        helper.setBlock(new BlockPos(2, 1, 2), ModBlocks.GARRISON_BOARD.get().defaultBlockState());
        helper.setBlock(new BlockPos(20, 1, 12), ModBlocks.GARRISON_BOARD.get().defaultBlockState());
        data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), foreign, 1);
        List<CustomPacketPayload> got = listen(owner);
        ServerHandlers.onRideCheckRequest(owner, new RideCheckRequestPayload(t.id(), Optional.empty(), Optional.of(own)));
        helper.assertTrue(accepted(got), "from the right board it is accepted, got " + lastResult(got));
        got.clear();
        Vec3 near = helper.absoluteVec(new Vec3(19.5, 1, 11.5));
        owner.setPos(near.x, near.y, near.z);
        ServerHandlers.onRideCheckRequest(owner, new RideCheckRequestPayload(t.id(), Optional.empty(), Optional.of(foreign)));
        helper.assertTrue(lastResult(got) != null && !lastResult(got).success() && cells(got).isEmpty(),
                "from a foreign settlement's board it is refused and nothing is sent");
        helper.succeed();
    }

    private static void capped(GameTestHelper helper) {
        arena(helper);
        fill(helper, 0, 3, 0, 24, 3, 14, Blocks.STONE); // a low roof over 375 columns
        ServerPlayer owner = player(helper, true, true);
        Territory t = territory(helper, owner, List.of(rect(helper, 0, 0, 24, 14)), List.of());
        List<CustomPacketPayload> got = listen(owner);
        ask(owner, t.id(), Optional.empty());
        List<RideBlockersPayload> sent = cells(got);
        helper.assertTrue(sent.size() == 1, "one payload, got " + sent.size());
        helper.assertTrue(sent.getFirst().cells().size() == RideCheck.MAX_BLOCKERS,
                "a huge blocked area is capped at 256 cells, got " + sent.getFirst().cells().size());
        helper.assertTrue(sent.getFirst().shape().equals(RideBlockersPayload.WHOLE), "a request without a shape is for the whole territory");
        helper.succeed();
    }

    private static void rateLimited(GameTestHelper helper) {
        arena(helper);
        ServerPlayer owner = player(helper, true, true);
        Territory t = territory(helper, owner, List.of(rect(helper, 0, 0, 10, 10)), List.of());
        List<CustomPacketPayload> got = listen(owner);
        // Uncached each time, so every request really runs the check; the request limiter allows a burst of 4.
        for (int i = 0; i < 100; i++) {
            MountedDutyCheck.clearCache();
            ask(owner, t.id(), Optional.empty());
        }
        long ok = got.stream().filter(p -> p instanceof ActionResultPayload r && r.success()).count();
        helper.assertTrue(ok == 4, "a burst of 4 checks is served, got " + ok);
        helper.assertTrue(lastResult(got) != null && !lastResult(got).success(), "the rest is refused with a message");
        helper.succeed();
    }
}
