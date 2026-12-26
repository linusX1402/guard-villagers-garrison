package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.CampService;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.CampAction;
import io.github.linusx1402.garrison.network.CampActionPayload;
import io.github.linusx1402.garrison.network.CampInfo;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.OrdersSync;
import io.github.linusx1402.garrison.network.OrdersTerritoryPayload;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** M4-S3: the orders scroll selects and draws the holder's camp; every camp shape is checked on the server against the camp rules. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CampScrollGameTests {
    private static final int Z = -168_000;
    private static final String CAMP = "message.guardvillagersgarrison.camp.";

    private CampScrollGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "scroll_select_camp_clears_territory", 200, 0, Z, CampScrollGameTests::selectClearsTerritory);
        M3aArena.register(event, "scroll_camp_without_camp_is_empty", 200, 2_000, Z, CampScrollGameTests::withoutCampIsEmpty);
        M3aArena.register(event, "scroll_camp_area_replaces", 200, 4_000, Z, CampScrollGameTests::areaReplaces);
        M3aArena.register(event, "scroll_camp_route_assigned", 200, 6_000, Z, CampScrollGameTests::routeAssignedByScroll);
        M3aArena.register(event, "scroll_camp_post_limit", 200, 6_000, Z, CampScrollGameTests::postLimit);
        M3aArena.register(event, "scroll_camp_rejects_outside_radius", 200, 8_000, Z, CampScrollGameTests::rejectsOutsideRadius);
        M3aArena.register(event, "scroll_camp_payload_resync_on_break", 200, 10_000, Z, CampScrollGameTests::resyncOnBreak);
    }

    // ---- helpers ------------------------------------------------------------------------------------------------

    /** A mock player on the ground at {@code at} with an orders scroll in the main hand; their camp is dropped afterwards. */
    private static ServerPlayer holder(M3aArena a, BlockPos at, boolean rank) {
        ServerPlayer player = a.player(at, rank);
        player.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        player.setOnGround(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        a.onRelease(() -> a.data().removeCamp(player.getUUID()));
        return player;
    }

    private static List<CustomPacketPayload> box(ServerPlayer player) {
        List<CustomPacketPayload> box = new ArrayList<>();
        GarrisonNetwork.intercept(player.getUUID(), box::add);
        return box;
    }

    private static void act(ServerPlayer player, CampAction action) {
        ServerHandlers.onCampAction(player, new CampActionPayload(action));
    }

    private static ActionResultPayload lastResult(List<CustomPacketPayload> box) {
        for (int i = box.size() - 1; i >= 0; i--) if (box.get(i) instanceof ActionResultPayload r) return r;
        return null;
    }

    private static String lastKey(List<CustomPacketPayload> box) {
        ActionResultPayload r = lastResult(box);
        if (r == null) return null;
        return r.message().getContents() instanceof TranslatableContents t ? t.getKey() : "?";
    }

    private static OrdersTerritoryPayload lastOrders(List<CustomPacketPayload> box) {
        for (int i = box.size() - 1; i >= 0; i--) if (box.get(i) instanceof OrdersTerritoryPayload p) return p;
        return null;
    }

    private static String key(GuardOrders.Result result) {
        if (result.success()) return "ok";
        return result.refusal().getContents() instanceof TranslatableContents t ? t.getKey() : "?";
    }

    private static Camp camp(M3aArena a, ServerPlayer owner) {
        return a.data().camp(owner.getUUID()).orElseThrow(() -> new AssertionError("camp exists"));
    }

    private static boolean hasCamp(ItemStack stack) {
        return stack.has(ModDataComponents.ACTIVE_CAMP.get());
    }

    private static boolean hasTerritory(ItemStack stack) {
        return stack.has(ModDataComponents.ACTIVE_TERRITORY.get());
    }

    private static CircleArea circle(BlockPos centre, int dx, int dz, int radius) {
        return CircleArea.of(centre.getX() + dx, centre.getZ() + dz, radius, centre.getY() - 2, centre.getY() + 6);
    }

    private static void config(M3aArena a, int radius, int posts) {
        int r = GarrisonConfig.CAMP_MAX_RADIUS.get();
        int p = GarrisonConfig.CAMP_MAX_POSTS.get();
        GarrisonConfig.CAMP_MAX_RADIUS.set(radius);
        GarrisonConfig.CAMP_MAX_POSTS.set(posts);
        a.onRelease(() -> {
            GarrisonConfig.CAMP_MAX_RADIUS.set(r);
            GarrisonConfig.CAMP_MAX_POSTS.set(p);
        });
    }

    // ---- tests ----------------------------------------------------------------------------------------------------

    private static void selectClearsTerritory(M3aArena a) {
        BlockPos feet = a.ground(4, 4);
        ServerPlayer owner = holder(a, feet, true);
        List<CustomPacketPayload> box = box(owner);
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0));
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        Territory t = Territory.create(UUID.randomUUID(), "T", s.id(), owner.getUUID());
        a.data().putTerritory(t);
        ItemStack scroll = owner.getMainHandItem();

        a.check(!CampService.select(owner, true).success(), "no camp yet: selecting is refused");
        a.check(!hasCamp(scroll), "a refusal sets nothing");
        a.check("ok".equals(key(CampService.setUp(owner))), "set up");

        a.check("ok".equals(key(TerritoryService.select(owner, t.id()))), "territory selected");
        a.check(hasTerritory(scroll) && !hasCamp(scroll), "the territory alone");
        act(owner, new CampAction.Select(true));
        a.check((CAMP + "selected").equals(lastKey(box)), "camp selected: " + lastKey(box));
        a.check(hasCamp(scroll) && !hasTerritory(scroll), "selecting the camp drops the territory");
        OrdersTerritoryPayload payload = SnapshotFactory.orders(owner);
        a.check(payload.camp().drawsCamp() && payload.territories().isEmpty() && payload.active().isEmpty(),
                "the payload carries only the selected camp: " + payload);
        a.check(lastOrders(box) != null && lastOrders(box).camp().drawsCamp(), "the selection was synced at once");

        a.check("ok".equals(key(TerritoryService.select(owner, t.id()))), "territory selected again");
        a.check(hasTerritory(scroll) && !hasCamp(scroll), "selecting a territory drops the camp");
        payload = SnapshotFactory.orders(owner);
        a.check(payload.camp().camp().isPresent() && !payload.camp().selected() && payload.active().equals(Optional.of(t.id())),
                "the camp is still offered, the territory is drawn: " + payload);

        act(owner, new CampAction.Select(true));
        act(owner, new CampAction.Select(false));
        a.check((CAMP + "deselected").equals(lastKey(box)), "camp deselected: " + lastKey(box));
        a.check(!hasCamp(scroll) && !hasTerritory(scroll), "nothing selected");

        // The first scroll in the inventory when no hand holds one; none at all is refused.
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        owner.getInventory().setItem(20, scroll);
        act(owner, new CampAction.Select(true));
        a.check(hasCamp(owner.getInventory().getItem(20)), "the inventory scroll got the camp");
        owner.getInventory().setItem(20, ItemStack.EMPTY);
        act(owner, new CampAction.Select(true));
        a.check("message.guardvillagersgarrison.territory.no_scroll".equals(lastKey(box)), "no scroll: " + lastKey(box));

        // No rank needed: a player without it selects and is sent the camp.
        ServerPlayer plain = holder(a, a.ground(8, 8), false);
        List<CustomPacketPayload> plainBox = box(plain);
        a.check("ok".equals(key(CampService.setUp(plain))), "set up without the rank");
        act(plain, new CampAction.Select(true));
        a.check(hasCamp(plain.getMainHandItem()), "selected without the rank");
        a.check(lastOrders(plainBox) != null && lastOrders(plainBox).camp().drawsCamp(), "the payload reaches a player without the rank");
        a.finish();
    }

    private static void withoutCampIsEmpty(M3aArena a) {
        ServerPlayer player = holder(a, a.ground(4, 4), false);
        List<CustomPacketPayload> box = box(player);
        ItemStack scroll = player.getMainHandItem();
        scroll.set(ModDataComponents.ACTIVE_CAMP.get(), Unit.INSTANCE);
        a.check(SnapshotFactory.orders(player).isEmpty(), "a stale camp marker draws nothing");
        OrdersSync.sync(player);
        a.check(!hasCamp(scroll), "the sync clears the stale marker");
        act(player, new CampAction.Select(true));
        a.check((CAMP + "no_camp").equals(lastKey(box)) && !hasCamp(scroll), "selecting without a camp is refused: " + lastKey(box));

        // Both markers (only by hand-edited data): the territory wins, the camp marker goes.
        a.check("ok".equals(key(CampService.setUp(player))), "set up");
        scroll.set(ModDataComponents.ACTIVE_CAMP.get(), Unit.INSTANCE);
        scroll.set(ModDataComponents.ACTIVE_TERRITORY.get(), UUID.randomUUID());
        OrdersSync.sync(player);
        a.check(!hasCamp(scroll) && hasTerritory(scroll), "never both after a sync");
        // An old scroll without either component keeps working: it is simply offered the camp.
        ItemStack old = new ItemStack(ModItems.ORDERS_SCROLL.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, old);
        OrdersTerritoryPayload payload = SnapshotFactory.orders(player);
        a.check(payload.camp().camp().isPresent() && !payload.camp().selected(), "an old scroll is offered the camp: " + payload);
        a.finish();
    }

    private static void areaReplaces(M3aArena a) {
        config(a, 24, 2);
        ServerPlayer owner = holder(a, a.ground(6, 6), false);
        List<CustomPacketPayload> box = box(owner);
        act(owner, new CampAction.SetUp());
        act(owner, new CampAction.Select(true));
        BlockPos c = camp(a, owner).centre().pos();
        Area first = circle(c, 3, 0, 8);
        act(owner, new CampAction.SetArea(first));
        a.check((CAMP + "area_set").equals(lastKey(box)), "first area: " + lastKey(box));
        a.check(camp(a, owner).area().equals(first), "the area is the drawn circle");
        a.check(lastOrders(box) != null && lastOrders(box).camp().camp().map(Camp::area).filter(first::equals).isPresent(),
                "the new area was synced");
        Area second = RectArea.of(c.getX() - 10, c.getY() - 2, c.getZ() - 6, c.getX() + 10, c.getY() + 6, c.getZ() + 6);
        act(owner, new CampAction.SetArea(second));
        a.check((CAMP + "area_set").equals(lastKey(box)), "second area: " + lastKey(box));
        a.check(camp(a, owner).area().equals(second), "the second area replaces the first");
        a.check(camp(a, owner).view(owner.getUUID()).areas().size() == 1, "still one area");
        a.check(lastOrders(box).camp().camp().orElseThrow().area().equals(second), "the replacement was synced");

        // A personal guard is selected, then the camp area is clicked: it guards the camp area.
        Guard guard = a.guard(a.ground(7, 6), GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())), true);
        Rosters.update(guard);
        act(owner, new CampAction.AssignGuard(guard.getUUID(), Optional.empty()));
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        a.check(duty.role() == GuardRole.CAMP, "the scroll assigns the camp: " + duty);
        a.finish();
    }

    /** P3: a selected personal guard and a click on the camp route (CampAction.AssignRoute): the guard patrols it; a one-point route is refused. */
    private static void routeAssignedByScroll(M3aArena a) {
        config(a, 24, 2);
        ServerPlayer owner = holder(a, a.ground(6, 6), false);
        List<CustomPacketPayload> box = box(owner);
        act(owner, new CampAction.SetUp());
        act(owner, new CampAction.Select(true));
        Guard guard = a.guard(a.ground(7, 6), GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())), true);
        Rosters.update(guard);
        BlockPos p0 = a.ground(4, 4);
        BlockPos p1 = a.ground(8, 4);
        act(owner, new CampAction.StartRoute(p0));
        act(owner, new CampAction.AssignRoute(guard.getUUID()));
        a.check(!(CAMP + "route_assigned").equals(lastKey(box)) && guard.getData(ModAttachments.GUARD_DUTY).role() != GuardRole.CAMP_ROUTE,
                "a one-point route is refused: " + lastKey(box));
        act(owner, new CampAction.InsertRoutePoint(0, p0, p1));
        act(owner, new CampAction.AssignRoute(guard.getUUID()));
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        a.check((CAMP + "route_assigned").equals(lastKey(box)) && duty.role() == GuardRole.CAMP_ROUTE
                && duty.routeId().equals(Optional.of(camp(a, owner).routes().getFirst().id())), "the scroll assigns the camp route: " + lastKey(box) + " " + duty);
        // Without the scroll in hand the order is refused, as for AssignGuard.
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        act(owner, new CampAction.AssignRoute(guard.getUUID()));
        a.check(lastKey(box) != null && lastKey(box).endsWith("no_scroll"), "no scroll, no order: " + lastKey(box));
        a.finish();
    }

    private static void postLimit(M3aArena a) {
        config(a, 24, 2);
        ServerPlayer owner = holder(a, a.ground(6, 6), false);
        List<CustomPacketPayload> box = box(owner);
        act(owner, new CampAction.SetUp());
        act(owner, new CampAction.Select(true));
        act(owner, new CampAction.AddPost(a.ground(8, 6), ""));
        a.check((CAMP + "post_added").equals(lastKey(box)), "first post: " + lastKey(box));
        act(owner, new CampAction.AddPost(a.ground(6, 9), "North"));
        a.check((CAMP + "post_added").equals(lastKey(box)), "second post: " + lastKey(box));
        Camp two = camp(a, owner);
        act(owner, new CampAction.AddPost(a.ground(4, 6), ""));
        a.check((CAMP + "limit_posts").equals(lastKey(box)), "third post refused: " + lastKey(box));
        a.check(camp(a, owner).equals(two), "the refusal changed nothing");
        CampInfo info = lastOrders(box).camp();
        a.check(info.maxPosts() == 2 && info.camp().orElseThrow().posts().size() == 2, "the payload has both posts and the limit: " + info);

        UUID first = two.posts().getFirst().id();
        act(owner, new CampAction.RenamePost(first, "Gate"));
        a.check((CAMP + "post_renamed").equals(lastKey(box)), "renamed: " + lastKey(box));
        a.check(camp(a, owner).post(first).orElseThrow().name().equals("Gate"), "the post has its new name");
        act(owner, new CampAction.RenamePost(UUID.randomUUID(), "Gate"));
        a.check((CAMP + "unknown_post").equals(lastKey(box)), "unknown post: " + lastKey(box));
        act(owner, new CampAction.RemovePost(first));
        a.check((CAMP + "post_removed").equals(lastKey(box)), "removed: " + lastKey(box));
        a.check(camp(a, owner).posts().size() == 1 && lastOrders(box).camp().camp().orElseThrow().posts().size() == 1,
                "one post left, and synced");
        a.finish();
    }

    private static void rejectsOutsideRadius(M3aArena a) {
        config(a, 10, 2);
        ServerPlayer owner = holder(a, a.ground(6, 6), false);
        List<CustomPacketPayload> box = box(owner);
        act(owner, new CampAction.SetUp());
        act(owner, new CampAction.Select(true));
        a.check(lastOrders(box).camp().maxRadius() == 10, "the payload carries the live radius");
        Camp before = camp(a, owner);
        BlockPos c = before.centre().pos();
        // An oversized shape from a client that skipped its own checks: the server refuses it with the camp rule.
        act(owner, new CampAction.SetArea(circle(c, 0, 0, 11)));
        a.check((CAMP + "too_far").equals(lastKey(box)), "circle of 11 under 10: " + lastKey(box));
        act(owner, new CampAction.SetArea(RectArea.of(c.getX() - 8, c.getY() - 2, c.getZ() - 8, c.getX() + 8, c.getY() + 6, c.getZ() + 8)));
        a.check((CAMP + "too_far").equals(lastKey(box)), "rectangle corners at 11.3: " + lastKey(box));
        act(owner, new CampAction.AddPost(a.ground(6 + 11, 6), ""));
        a.check((CAMP + "too_far").equals(lastKey(box)), "post 11 blocks out: " + lastKey(box));
        a.check(camp(a, owner).equals(before), "refusals change nothing");

        // A camp in another dimension: the payload still offers it, but edits from here are refused.
        Camp nether = new Camp(before.id(), GlobalPos.of(Level.NETHER, c), before.area(), List.of());
        a.data().putCamp(owner.getUUID(), nether);
        OrdersTerritoryPayload payload = SnapshotFactory.orders(owner);
        a.check(payload.camp().drawsCamp() && payload.camp().camp().orElseThrow().dimension().equals(Level.NETHER),
                "the other-dimension camp stays selected: " + payload);
        act(owner, new CampAction.SetArea(circle(c, 0, 0, 4)));
        a.check((CAMP + "wrong_dimension").equals(lastKey(box)), "edit from another dimension refused: " + lastKey(box));
        a.check(camp(a, owner).equals(nether), "unchanged");
        a.finish();
    }

    private static void resyncOnBreak(M3aArena a) {
        ServerPlayer owner = holder(a, a.ground(6, 6), false);
        List<CustomPacketPayload> box = box(owner);
        act(owner, new CampAction.SetUp());
        a.check(lastOrders(box) != null && lastOrders(box).camp().camp().isPresent() && !lastOrders(box).camp().selected(),
                "set up syncs the offered camp");
        act(owner, new CampAction.Select(true));
        a.check(lastOrders(box).camp().drawsCamp(), "selected and synced");
        int sent = box.size();
        OrdersSync.sync(owner);
        a.check(box.size() == sent, "an unchanged payload is not sent again");
        act(owner, new CampAction.Break());
        a.check((CAMP + "broken").equals(lastKey(box)), "broken: " + lastKey(box));
        a.check(!hasCamp(owner.getMainHandItem()), "the break cleared the selection on the scroll");
        OrdersTerritoryPayload last = lastOrders(box);
        a.check(last != null && last.isEmpty(), "the client was told there is nothing to draw: " + last);
        a.finish();
    }
}
