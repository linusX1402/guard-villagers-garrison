package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.MountedDutyCheck;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.PersonalAction;
import io.github.linusx1402.garrison.network.PersonalActionPayload;
import io.github.linusx1402.garrison.network.RideBlockersPayload;
import io.github.linusx1402.garrison.network.ServerHandlers;
import java.util.ArrayList;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The mounted duty check wired into the orders (B3-1): refusals, blockers, foot guards, Mount, camps. Nothing walks here. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RideCheckOrdersGameTests {
    private static final int X0 = -2, X1 = 26, Z0 = -2, Z1 = 16;

    private RideCheckOrdersGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "ride_orders_route_ladder_refused_ramp_passes", RideCheckOrdersGameTests::routeLadder);
        register(event, "ride_orders_far_detour_refused", RideCheckOrdersGameTests::farDetour);
        register(event, "ride_orders_area_indoors_refused", RideCheckOrdersGameTests::areaIndoors);
        register(event, "ride_orders_post_corridor_refused", RideCheckOrdersGameTests::postCorridor);
        register(event, "ride_orders_unloaded_leg", RideCheckOrdersGameTests::unloadedLeg);
        register(event, "ride_orders_mount_refused_on_foot", RideCheckOrdersGameTests::mountRefused);
        register(event, "ride_orders_camp_refused", RideCheckOrdersGameTests::campRefused);
        register(event, "ride_orders_reachable_post_accepted", RideCheckOrdersGameTests::reachablePost);
        register(event, "ride_orders_personal_camp_refusal_sends_blockers", RideCheckOrdersGameTests::personalCampBlockers);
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
        fill(helper, X0, 1, Z0, X1, 4, Z0, Blocks.STONE);
        fill(helper, X0, 1, Z1, X1, 4, Z1, Blocks.STONE);
        fill(helper, X0, 1, Z0, X0, 4, Z1, Blocks.STONE);
        fill(helper, X1, 1, Z0, X1, 4, Z1, Blocks.STONE);
    }

    private static GarrisonData data(GameTestHelper helper) {
        return GarrisonData.get(helper.getLevel().getServer());
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer owner(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        data(helper).updateStanding(player.getUUID(), s -> s.withCommander(true));
        return player;
    }

    private static Settlement settlement(GameTestHelper helper) {
        return data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(),
                helper.absolutePos(new BlockPos(0, 1, 0)), 1);
    }

    private static GuardDuty member(Settlement s, ServerPlayer owner) {
        return GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L)).withCommander(Optional.of(owner.getUUID()));
    }

    private static Guard footGuard(GameTestHelper helper, GuardDuty duty) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        guard.setData(ModAttachments.GUARD_DUTY, duty);
        return guard;
    }

    /** A guard on its own, linked horse: the real state {@code Mounts.ridesOwnMount} reads. */
    private static Guard mountedGuard(GameTestHelper helper, GuardDuty duty) {
        Guard guard = footGuard(helper, duty);
        Horse horse = helper.spawn(EntityTypes.HORSE, new BlockPos(2, 1, 2));
        horse.setNoAi(true);
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(horse.getUUID()), true, 0L));
        helper.assertTrue(guard.startRiding(horse, true, false), "the guard should board its horse");
        return guard;
    }

    private static Territory territory(GameTestHelper helper, Settlement s, ServerPlayer owner, List<AreaEntry> areas,
                                       List<Post> posts, List<PatrolRoute> routes) {
        Territory t = new Territory(UUID.randomUUID(), "T", s.id(), owner.getUUID(), areas, posts, routes);
        data(helper).putTerritory(t);
        return t;
    }

    private static List<PatrolRoute> route(GameTestHelper helper, BlockPos a, BlockPos b) {
        return TestRoutes.of(List.of(helper.absolutePos(a), helper.absolutePos(b)));
    }

    private static AreaEntry rect(GameTestHelper helper, int x0, int z0, int x1, int z1) {
        BlockPos lo = helper.absolutePos(new BlockPos(x0, 1, z0));
        BlockPos hi = helper.absolutePos(new BlockPos(x1, 2, z1));
        return new AreaEntry(UUID.randomUUID(), new RectArea(lo.getX(), lo.getY(), lo.getZ(), hi.getX(), hi.getY(), hi.getZ()));
    }

    private static boolean refusedWith(GuardOrders.Result r, String key) {
        return !r.success() && r.refusal().getContents() instanceof TranslatableContents t && t.getKey().endsWith("." + key);
    }

    private static boolean has(GuardOrders.Result r, Rideable.Reason reason) {
        return r.blockers().stream().anyMatch(b -> b.reason() == reason);
    }

    private static void tower(GameTestHelper helper) {
        fill(helper, 8, 1, Z0 + 1, X1 - 1, 4, Z1 - 1, Blocks.STONE);
        for (int y = 1; y <= 4; y++) {
            helper.setBlock(new BlockPos(7, y, 5), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }
    }

    private static void routeLadder(GameTestHelper helper) {
        arena(helper);
        tower(helper);
        ServerPlayer owner = owner(helper);
        Settlement s = settlement(helper);
        Territory t = territory(helper, s, owner, List.of(), List.of(), route(helper, new BlockPos(2, 1, 5), new BlockPos(13, 5, 5)));
        UUID routeId = t.routes().getFirst().id();
        Guard foot = footGuard(helper, member(s, owner));
        helper.assertTrue(GuardOrders.assignRoute(owner, foot, t.id(), routeId).success(), "a foot guard is never checked");

        Guard rider = mountedGuard(helper, member(s, owner));
        GuardOrders.Result refused = GuardOrders.assignRoute(owner, rider, t.id(), routeId);
        helper.assertTrue(refusedWith(refused, "duty_not_rideable"), "a ladder leg is refused, got " + refused.refusal());
        helper.assertTrue(refused.blockers().stream().anyMatch(b -> b.reason() == Rideable.Reason.LADDER
                && helper.relativePos(b.pos()).getX() == 7 && helper.relativePos(b.pos()).getZ() == 5),
                "the ladder cell is a blocker, got " + refused.blockers());
        helper.assertTrue(rider.getData(ModAttachments.GUARD_DUTY).role() == GuardRole.UNASSIGNED, "the old duty stays");

        for (int x = 4; x <= 7; x++) fill(helper, x, 1, 9, x, x - 3, 10, Blocks.STONE);
        MountedDutyCheck.clearCache();
        helper.assertTrue(GuardOrders.assignRoute(owner, rider, t.id(), routeId).success(), "a ramp four blocks aside passes");
        helper.assertTrue(rider.getData(ModAttachments.GUARD_DUTY).role() == GuardRole.PATROL, "now on patrol");
        helper.succeed();
    }

    private static void farDetour(GameTestHelper helper) {
        arena(helper);
        fill(helper, 10, 1, Z0 + 1, 10, 2, 13, Blocks.STONE);
        for (int y = 1; y <= 2; y++) {
            helper.setBlock(new BlockPos(9, y, 1), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST));
        }
        ServerPlayer owner = owner(helper);
        Settlement s = settlement(helper);
        Territory t = territory(helper, s, owner, List.of(), List.of(), route(helper, new BlockPos(5, 1, 1), new BlockPos(15, 1, 1)));
        Guard rider = mountedGuard(helper, member(s, owner));
        GuardOrders.Result r = GuardOrders.assignRoute(owner, rider, t.id(), t.routes().getFirst().id());
        helper.assertTrue(refusedWith(r, "duty_not_rideable") && !r.blockers().isEmpty(), "a far detour is refused with blockers, got " + r.refusal());
        helper.succeed();
    }

    private static void areaIndoors(GameTestHelper helper) {
        arena(helper);
        fill(helper, 0, 3, 0, 15, 3, 14, Blocks.STONE); // a low roof over most of the area
        ServerPlayer owner = owner(helper);
        Settlement s = settlement(helper);
        Territory t = territory(helper, s, owner, List.of(rect(helper, 0, 0, 20, 14)), List.of(), List.of());
        Guard rider = mountedGuard(helper, member(s, owner));
        GuardOrders.Result r = GuardOrders.assign(owner, rider, t.id(), GuardRole.AREA, Optional.empty());
        helper.assertTrue(refusedWith(r, "duty_not_rideable") && has(r, Rideable.Reason.LOW_CEILING), "mostly indoors is refused, got " + r.refusal() + " " + r.blockers());
        fill(helper, 0, 3, 0, 15, 3, 14, Blocks.AIR);
        MountedDutyCheck.clearCache();
        helper.assertTrue(GuardOrders.assign(owner, rider, t.id(), GuardRole.AREA, Optional.empty()).success(), "open ground passes");
        helper.succeed();
    }

    private static void postCorridor(GameTestHelper helper) {
        arena(helper);
        fill(helper, 5, 1, 4, 15, 4, 4, Blocks.STONE);
        fill(helper, 5, 1, 6, 15, 4, 6, Blocks.STONE);
        ServerPlayer owner = owner(helper);
        Settlement s = settlement(helper);
        Post post = new Post(UUID.randomUUID(), helper.absolutePos(new BlockPos(10, 1, 5)));
        Territory t = territory(helper, s, owner, List.of(), List.of(post), List.of());
        Guard rider = mountedGuard(helper, member(s, owner));
        GuardOrders.Result r = GuardOrders.assign(owner, rider, t.id(), GuardRole.POST, Optional.of(post.id()));
        helper.assertTrue(refusedWith(r, "duty_not_rideable") && has(r, Rideable.Reason.NARROW), "a 1-wide corridor post is refused, got " + r.refusal() + " " + r.blockers());
        helper.assertTrue(rider.getData(ModAttachments.GUARD_DUTY).role() == GuardRole.UNASSIGNED, "the old duty stays");
        helper.succeed();
    }

    private static void unloadedLeg(GameTestHelper helper) {
        arena(helper);
        BlockPos far = helper.absolutePos(new BlockPos(1, 1, 1)).offset(1_000_000, 0, 1_000_000);
        helper.assertTrue(!helper.getLevel().hasChunkAt(far), "precondition: the far chunk is not loaded");
        ServerPlayer owner = owner(helper);
        Settlement s = settlement(helper);
        Territory t = territory(helper, s, owner, List.of(), List.of(),
                TestRoutes.of(List.of(helper.absolutePos(new BlockPos(2, 1, 5)), far)));
        Guard rider = mountedGuard(helper, member(s, owner));
        GuardOrders.Result r = GuardOrders.assignRoute(owner, rider, t.id(), t.routes().getFirst().id());
        helper.assertTrue(refusedWith(r, "ride_check_unloaded") && has(r, Rideable.Reason.UNLOADED), "an unloaded leg gives unloaded, got " + r.refusal());
        helper.assertTrue(!helper.getLevel().hasChunkAt(far), "the check must not load the chunk");
        helper.succeed();
    }

    private static void mountRefused(GameTestHelper helper) {
        arena(helper);
        tower(helper);
        ServerPlayer owner = owner(helper);
        Settlement s = settlement(helper);
        Territory t = territory(helper, s, owner, List.of(), List.of(), route(helper, new BlockPos(2, 1, 5), new BlockPos(13, 5, 5)));
        Guard guard = footGuard(helper, member(s, owner).withRole(GuardRole.PATROL).withTerritoryId(Optional.of(t.id()))
                .withRouteId(Optional.of(t.routes().getFirst().id())));
        Horse horse = helper.spawn(EntityTypes.HORSE, new BlockPos(4, 1, 2));
        horse.setNoAi(true);
        horse.setTamed(true);
        horse.setOwner(owner);
        horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        GuardOrders.Result r = GuardOrders.mount(owner, guard);
        helper.assertTrue(refusedWith(r, "duty_not_rideable") && has(r, Rideable.Reason.LADDER), "Mount with an unrideable duty is refused, got " + r.refusal());
        helper.assertTrue(guard.getVehicle() == null && DutyState.of(guard).mountTarget() == null, "the guard stays on foot, nothing pending");
        // HOME and STAY are never checked.
        guard.setData(ModAttachments.GUARD_DUTY, guard.getData(ModAttachments.GUARD_DUTY).withRole(GuardRole.HOME));
        helper.assertTrue(GuardOrders.mount(owner, guard).success(), "a home guard is not checked");
        helper.succeed();
    }

    /** A post on open ground several blocks from the rider: the approach leg passes, the order is accepted. */
    private static void reachablePost(GameTestHelper helper) {
        arena(helper);
        ServerPlayer owner = owner(helper);
        Settlement s = settlement(helper);
        Post post = new Post(UUID.randomUUID(), helper.absolutePos(new BlockPos(14, 1, 9)));
        Territory t = territory(helper, s, owner, List.of(), List.of(post), List.of());
        Guard rider = mountedGuard(helper, member(s, owner));
        GuardOrders.Result r = GuardOrders.assign(owner, rider, t.id(), GuardRole.POST, Optional.of(post.id()));
        helper.assertTrue(r.success(), "a reachable post on open ground is accepted, got " + r.refusal() + " " + r.blockers());
        helper.assertTrue(rider.getData(ModAttachments.GUARD_DUTY).role() == GuardRole.POST, "now on the post");
        helper.succeed();
    }

    /** S2: a refused "Guard camp" from the Personal Guards screen sends the cells, not only the message. */
    private static void personalCampBlockers(GameTestHelper helper) {
        arena(helper);
        fill(helper, 0, 3, 0, 15, 3, 14, Blocks.STONE); // a low roof over the whole camp
        ServerPlayer owner = owner(helper);
        BlockPos centre = helper.absolutePos(new BlockPos(5, 1, 5));
        AreaEntry area = rect(helper, 0, 0, 15, 14);
        Camp camp = new Camp(UUID.randomUUID(), GlobalPos.of(helper.getLevel().dimension(), centre), area.area(), List.of(),
                route(helper, new BlockPos(2, 1, 5), new BlockPos(13, 1, 5)));
        data(helper).putCamp(owner.getUUID(), camp);
        Guard rider = mountedGuard(helper, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())));
        Rosters.update(rider);
        List<CustomPacketPayload> got = new ArrayList<>();
        GarrisonNetwork.intercept(owner.getUUID(), got::add);
        try {
            ServerHandlers.onPersonalAction(owner, new PersonalActionPayload(new PersonalAction.GuardCamp(rider.getUUID(), Optional.empty())));
            List<RideBlockersPayload> cells = got.stream().filter(RideBlockersPayload.class::isInstance).map(RideBlockersPayload.class::cast)
                    .filter(p -> !p.cells().isEmpty()).toList();
            helper.assertTrue(cells.size() == 1 && cells.getFirst().territory().equals(owner.getUUID()), "the refused order sends the blockers, got " + cells.size());
            helper.assertTrue(rider.getData(ModAttachments.GUARD_DUTY).role() == GuardRole.UNASSIGNED, "the old duty stays");
        } finally {
            data(helper).removeCamp(owner.getUUID());
            data(helper).removeRoster(rider.getUUID());
        }
        helper.succeed();
    }

    private static void campRefused(GameTestHelper helper) {
        arena(helper);
        fill(helper, 0, 3, 0, 15, 3, 14, Blocks.STONE); // a low roof over the whole camp
        ServerPlayer owner = owner(helper);
        BlockPos centre = helper.absolutePos(new BlockPos(5, 1, 5));
        Post post = new Post(UUID.randomUUID(), helper.absolutePos(new BlockPos(8, 1, 8)));
        AreaEntry area = rect(helper, 0, 0, 15, 14);
        Camp camp = new Camp(UUID.randomUUID(), GlobalPos.of(helper.getLevel().dimension(), centre), area.area(), List.of(post),
                route(helper, new BlockPos(2, 1, 5), new BlockPos(13, 1, 5)));
        data(helper).putCamp(owner.getUUID(), camp);
        try {
            Guard rider = mountedGuard(helper, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())));
            GuardOrders.Result a = GuardOrders.assignCamp(owner, rider, Optional.empty());
            helper.assertTrue(refusedWith(a, "duty_not_rideable"), "the camp area is refused, got " + a.refusal());
            GuardOrders.Result p = GuardOrders.assignCamp(owner, rider, Optional.of(post.id()));
            helper.assertTrue(refusedWith(p, "duty_not_rideable") && has(p, Rideable.Reason.LOW_CEILING), "the camp post is refused, got " + p.refusal());
            GuardOrders.Result r = GuardOrders.assignCampRoute(owner, rider);
            helper.assertTrue(refusedWith(r, "duty_not_rideable") && !r.blockers().isEmpty(), "the camp route is refused, got " + r.refusal());
            helper.assertTrue(rider.getData(ModAttachments.GUARD_DUTY).role() == GuardRole.UNASSIGNED, "the old duty stays");
            Guard foot = footGuard(helper, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())));
            helper.assertTrue(GuardOrders.assignCamp(owner, foot, Optional.empty()).success(), "a foot guard is never checked");
        } finally {
            data(helper).removeCamp(owner.getUUID());
        }
        helper.succeed();
    }
}
