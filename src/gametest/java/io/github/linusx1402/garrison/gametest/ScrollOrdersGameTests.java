package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.ai.DutyState;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.Items;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.CampService;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.network.*;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** M3-S1: one guard per post, unassign, move home, scroll orders by guard, the scroll's selected guard, followers and fixed numbers. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ScrollOrdersGameTests {
    private static final int Z = -176_000;
    private static final String MESSAGE = "message.guardvillagersgarrison.";

    private ScrollOrdersGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "orders_post_taken", 200, 0, Z, ScrollOrdersGameTests::postTaken);
        M3aArena.register(event, "orders_camp_post_taken", 200, 2_000, Z, ScrollOrdersGameTests::campPostTaken);
        M3aArena.register(event, "orders_unassign", 200, 4_000, Z, ScrollOrdersGameTests::unassign);
        M3aArena.register(event, "orders_move_home", 200, 6_000, Z, ScrollOrdersGameTests::moveHome);
        M3aArena.register(event, "orders_scroll_range", 200, 8_000, Z, ScrollOrdersGameTests::scrollRange);
        M3aArena.register(event, "orders_guard_focus", 200, 10_000, Z, ScrollOrdersGameTests::focus);
        M3aArena.register(event, "orders_followers", 200, 12_000, Z, ScrollOrdersGameTests::followers);
        M3aArena.register(event, "orders_guard_numbers", 200, 14_000, Z, ScrollOrdersGameTests::numbers);
        M3aArena.register(event, "orders_focus_logout", 200, 16_000, Z, ScrollOrdersGameTests::focusLogout);
        M3aArena.register(event, "orders_focus_dimension", 200, 18_000, Z, ScrollOrdersGameTests::focusDimension);
        M3aArena.register(event, "orders_home_dimension", 200, 20_000, Z, ScrollOrdersGameTests::homeDimension);
        M3aArena.register(event, "orders_camp_stale_home", 200, 22_000, Z, ScrollOrdersGameTests::campStaleHome);
        M3aArena.register(event, "orders_doubled_post", 200, 24_000, Z, ScrollOrdersGameTests::doubledPost);
        M3aArena.register(event, "orders_mount_horse", 200, 26_000, Z, ScrollOrdersGameTests::mountHorse);
    }

    // ---- helpers ------------------------------------------------------------------------------------------------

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

    private static <T> T last(List<CustomPacketPayload> box, Class<T> type) {
        for (int i = box.size() - 1; i >= 0; i--) if (type.isInstance(box.get(i))) return type.cast(box.get(i));
        return null;
    }

    private static String key(Component message) {
        return message.getContents() instanceof TranslatableContents t ? t.getKey().replace(MESSAGE, "") : "?";
    }

    private static String key(GuardOrders.Result result) {
        return result.success() ? "ok" : key(result.refusal());
    }

    /** The answer to {@code call}: "ok" or the refusal key. */
    private static String answer(List<CustomPacketPayload> box, Runnable call) {
        box.clear();
        call.run();
        ActionResultPayload r = last(box, ActionResultPayload.class);
        return r == null ? "none" : r.success() ? "ok" : key(r.message());
    }

    private static void expect(M3aArena a, String expected, String got, String what) {
        a.check(expected.equals(got), what + ": expected " + expected + " but got " + got);
    }

    private static void orders(ServerPlayer player, UUID territory, OrdersAction action) {
        ServerHandlers.onOrdersAction(player, new OrdersActionPayload(territory, action));
    }

    private static void guardAction(ServerPlayer player, Guard guard, GuardAction action) {
        ServerHandlers.onGuardAction(player, new GuardActionPayload(guard.getId(), Optional.empty(), action));
    }

    private static void camp(ServerPlayer player, CampAction action) {
        ServerHandlers.onCampAction(player, new CampActionPayload(action));
    }

    private static void select(ServerPlayer player, UUID guard) {
        ServerHandlers.onGuardFocus(player, new GuardFocusPayload(Optional.ofNullable(guard)));
    }

    private static Settlement settlement(M3aArena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0));
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    /** A territory with an area, two posts and one route near the centre. */
    private static Territory territory(M3aArena a, Settlement s, ServerPlayer owner) {
        BlockPos c = s.center();
        Territory t = new Territory(UUID.randomUUID(), "Gate", s.id(),
                List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(c.getX() - 4, c.getY() - 3, c.getZ() - 4, c.getX() + 4, c.getY() + 5, c.getZ() + 4))),
                List.of(new Post(UUID.randomUUID(), a.ground(3, 0), "East"), new Post(UUID.randomUUID(), a.ground(-3, 0), "West")),
                List.of(new PatrolRoute(UUID.randomUUID(), "Walk", List.of(a.ground(2, 2), a.ground(-2, 2)))));
        a.data().putTerritory(t);
        return t;
    }

    private static Guard member(M3aArena a, Settlement s, BlockPos at, String name) {
        return listed(a, a.guard(at, GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(at(a, at)))
                .withMembership(Membership.NONE.joined(s.id(), 1L)), true), name);
    }

    private static Guard personal(M3aArena a, ServerPlayer owner, BlockPos at, String name) {
        return listed(a, a.guard(at, GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(at(a, at)))
                .withCommander(Optional.of(owner.getUUID())), true), name);
    }

    private static Guard listed(M3aArena a, Guard guard, String name) {
        if (!name.isEmpty()) guard.setCustomName(Component.literal(name));
        Rosters.update(guard);
        a.onRelease(() -> a.data().removeRoster(guard.getUUID()));
        return guard;
    }

    private static GlobalPos at(M3aArena a, BlockPos pos) {
        return GlobalPos.of(a.level.dimension(), pos);
    }

    private static void unload(Guard guard) {
        Rosters.update(guard);
        guard.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
    }

    private static GuardOrders.Result post(ServerPlayer player, Guard guard, Territory t, int post) {
        return GuardOrders.assign(player, guard, t.id(), GuardRole.POST, Optional.of(t.posts().get(post).id()));
    }

    // ---- posts ----------------------------------------------------------------------------------------------------

    private static void postTaken(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        List<CustomPacketPayload> box = box(owner);
        Territory t = territory(a, s, owner);
        UUID east = t.posts().get(0).id();
        Guard ulf = member(a, s, a.ground(1, 1), "Ulf");
        Guard rex = member(a, s, a.ground(1, 2), "Rex");

        // Both in the same tick: the live duty of the first counts, whatever the roster says.
        expect(a, "ok", key(post(owner, ulf, t, 0)), "the post is free");
        GuardOrders.Result second = post(owner, rex, t, 0);
        expect(a, "order.post_taken", key(second), "a second guard in the same tick");
        a.check(second.refusal().getContents() instanceof TranslatableContents c && List.of(c.getArgs()).equals(List.of("Ulf")),
                "the refusal names the holder: " + second.refusal());
        a.check(M3aArena.duty(rex).role() == GuardRole.HOME && M3aArena.duty(rex).postId().isEmpty(), "a refusal changes nothing");
        expect(a, "ok", key(post(owner, ulf, t, 0)), "the holder may be assigned again");
        expect(a, "order.post_taken", answer(box, () -> orders(owner, t.id(), new OrdersAction.AssignPost(rex.getUUID(), east))), "by scroll");
        expect(a, "order.post_taken", answer(box, () -> guardAction(owner, rex,
                new GuardAction.Assign(t.id(), GuardRole.POST, Optional.of(east), Optional.empty()))), "by guard order");

        // Unloaded: the roster keeps the post.
        unload(ulf);
        expect(a, "order.post_taken", key(post(owner, rex, t, 0)), "an unloaded holder keeps its post");
        OrdersTerritoryPayload drawn = SnapshotFactory.orders(owner);
        a.check(drawn.assignedAt(east).equals(Optional.of(new Assigned(east, 1, "Ulf"))), "the unloaded holder is shown: " + drawn.assigned());

        expect(a, "ok", answer(box, () -> orders(owner, t.id(), new OrdersAction.AssignPost(rex.getUUID(), t.posts().get(1).id()))), "the other post");
        OrdersTerritoryPayload pushed = last(box, OrdersTerritoryPayload.class);
        a.check(pushed != null && pushed.assignedAt(t.posts().get(1).id()).isPresent(), "the scroll view was refreshed at once");
        expect(a, "ok", answer(box, () -> orders(owner, t.id(), new OrdersAction.AssignArea(rex.getUUID()))), "an area takes any number");
        a.check(SnapshotFactory.orders(owner).assignedAt(t.id()).equals(Optional.of(new Assigned(t.id(), 1, "Rex"))), "area guards under the territory id");
        TerritoryStatus status = SnapshotFactory.board(owner, a.level, s).territories().getFirst().status();
        a.check(status.assignedAt(east).isPresent() && status.assignedAt(t.id()).isPresent() && status.assigned().size() == 2,
                "the board counts them too: " + status.assigned());

        a.data().removeRoster(ulf.getUUID());
        expect(a, "ok", key(post(owner, rex, t, 0)), "free once the holder is gone");
        a.finish();
    }

    private static void campPostTaken(M3aArena a) {
        ServerPlayer owner = holder(a, a.ground(0, 0), false);
        List<CustomPacketPayload> box = box(owner);
        expect(a, "ok", key(CampService.setUp(owner)), "set up");
        expect(a, "ok", key(CampService.addPost(owner, a.ground(3, 3), "")), "camp post");
        Camp camp = a.data().camp(owner.getUUID()).orElseThrow();
        Optional<UUID> post = Optional.of(camp.posts().getFirst().id());
        Guard ulf = personal(a, owner, a.ground(1, 1), "Ulf");
        Guard rex = personal(a, owner, a.ground(1, 2), "Rex");

        expect(a, "ok", answer(box, () -> camp(owner, new CampAction.AssignGuard(ulf.getUUID(), post))), "by scroll");
        a.check(M3aArena.duty(ulf).role() == GuardRole.CAMP_POST && M3aArena.duty(ulf).postId().equals(post), "on the camp post");
        expect(a, "order.post_taken", answer(box, () -> camp(owner, new CampAction.AssignGuard(rex.getUUID(), post))), "taken");
        unload(ulf);
        expect(a, "order.post_taken", key(GuardOrders.assignCamp(owner, rex, post)), "taken by an unloaded guard");
        expect(a, "ok", answer(box, () -> camp(owner, new CampAction.AssignGuard(rex.getUUID(), Optional.empty()))), "the camp area");
        List<Assigned> assigned = SnapshotFactory.orders(owner).assigned();
        a.check(Assigned.at(assigned, post.get()).equals(Optional.of(new Assigned(post.get(), 1, "Ulf")))
                && Assigned.at(assigned, camp.id()).equals(Optional.of(new Assigned(camp.id(), 1, "Rex"))), "both in the scroll view: " + assigned);

        // Another player's guard: refused, also for someone it takes orders from (the owner's trust, no rank needed).
        ServerPlayer other = holder(a, a.ground(2, 0), false);
        expect(a, "ok", key(CampService.setUp(other)), "set up");
        List<CustomPacketPayload> otherBox = box(other);
        GuardDuty kept = M3aArena.duty(rex);
        Runnable toOwnCamp = () -> camp(other, new CampAction.AssignGuard(rex.getUUID(), Optional.empty()));
        expect(a, "order.denied", answer(otherBox, toOwnCamp), "a foreign guard");
        a.data().updateStanding(owner.getUUID(), st -> st.withTrusted(other.getUUID(), true));
        expect(a, "camp.other_owner", answer(otherBox, toOwnCamp), "trusted without the rank");
        a.data().updateStanding(other.getUUID(), st -> st.withCommander(true));
        expect(a, "camp.other_owner", answer(otherBox, toOwnCamp), "trusted with the rank");
        a.check(M3aArena.duty(rex).equals(kept), "refusals changed nothing");
        a.finish();
    }

    // ---- unassign and home ------------------------------------------------------------------------------------------

    private static void unassign(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        List<CustomPacketPayload> box = box(owner);
        Territory t = territory(a, s, owner);
        Guard ulf = member(a, s, a.ground(1, 1), "Ulf");
        GuardDuty before = M3aArena.duty(ulf);

        expect(a, "order.no_duty", answer(box, () -> guardAction(owner, ulf, new GuardAction.Unassign())), "nothing to end");
        expect(a, "ok", key(post(owner, ulf, t, 0)), "post");
        expect(a, "ok", answer(box, () -> guardAction(owner, ulf, new GuardAction.Unassign())), "member");
        a.check(M3aArena.duty(ulf).equals(before), "back home as before, still a member: " + M3aArena.duty(ulf));
        Rosters.update(ulf);
        a.check(a.data().rosterEntry(ulf.getUUID()).orElseThrow().post().isEmpty(), "off the roster's post");
        expect(a, "ok", key(GuardOrders.assignRoute(owner, ulf, t.id(), t.routes().getFirst().id())), "route");
        expect(a, "ok", key(GuardOrders.unassign(owner, ulf)), "route guard");
        a.check(M3aArena.duty(ulf).routeId().isEmpty() && M3aArena.duty(ulf).territoryId().isEmpty(), "no route any more");

        // An owned member keeps owner and settlement.
        Guard owned = listed(a, a.guard(a.ground(2, 1), before.withRole(GuardRole.AREA).withTerritoryId(Optional.of(t.id()))
                .withCommander(Optional.of(owner.getUUID())), true), "Rex");
        ServerPlayer stranger = holder(a, a.ground(1, 0), false);
        List<CustomPacketPayload> strangerBox = box(stranger);
        String denied = answer(strangerBox, () -> guardAction(stranger, owned, new GuardAction.Unassign()));
        a.check(!denied.equals("ok") && !denied.equals("none") && M3aArena.duty(owned).role() == GuardRole.AREA, "no authority: " + denied);
        expect(a, "ok", key(GuardOrders.unassign(owner, owned)), "owned member");
        a.check(M3aArena.duty(owned).role() == GuardRole.HOME && M3aArena.duty(owned).owner().equals(Optional.of(owner.getUUID()))
                && M3aArena.duty(owned).membership().settlement().equals(Optional.of(s.id())), "owner and settlement stay");

        // The same guard on the Personal Guards screen: the owner ends its duty and it stays a member, a stranger is refused.
        owned.setData(ModAttachments.GUARD_DUTY, M3aArena.duty(owned).withRole(GuardRole.AREA).withTerritoryId(Optional.of(t.id())));
        Rosters.update(owned);
        List<CustomPacketPayload> strangerScreen = box(stranger);
        String strangerScreenAnswer = answer(strangerScreen,
                () -> ServerHandlers.onPersonalAction(stranger, new PersonalActionPayload(new PersonalAction.Unassign(owned.getUUID()))));
        a.check(M3aArena.duty(owned).role() == GuardRole.AREA, "a foreign guard stays on its duty: " + strangerScreenAnswer);
        ServerHandlers.onPersonalAction(owner, new PersonalActionPayload(new PersonalAction.Unassign(owned.getUUID())));
        a.check(M3aArena.duty(owned).role() == GuardRole.HOME && M3aArena.duty(owned).owner().equals(Optional.of(owner.getUUID()))
                && M3aArena.duty(owned).membership().settlement().equals(Optional.of(s.id())),
                "a settlement guard on territory duty is unassigned on the screen and stays a member: " + M3aArena.duty(owned));

        // A camp guard, on the Personal Guards screen.
        expect(a, "ok", key(CampService.setUp(owner)), "set up");
        Guard mine = personal(a, owner, a.ground(0, 2), "Bob");
        expect(a, "ok", key(GuardOrders.assignCamp(owner, mine, Optional.empty())), "camp");
        ServerHandlers.onPersonalAction(owner, new PersonalActionPayload(new PersonalAction.Unassign(mine.getUUID())));
        a.check(M3aArena.duty(mine).role() == GuardRole.HOME && M3aArena.duty(mine).owner().equals(Optional.of(owner.getUUID())), "camp guard sent home");
        a.finish();
    }

    private static void moveHome(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        List<CustomPacketPayload> box = box(owner);
        Territory t = territory(a, s, owner);
        Guard ulf = member(a, s, a.ground(1, 1), "Ulf");
        expect(a, "ok", key(post(owner, ulf, t, 0)), "post");
        BlockPos spot = a.ground(5, 5);

        GuardDuty posted = M3aArena.duty(ulf);
        expect(a, "ok", answer(box, () -> guardAction(owner, ulf, new GuardAction.MoveHome(spot))), "move the home of a posted guard");
        a.check(M3aArena.duty(ulf).equals(posted.withHome(Optional.of(at(a, spot)))), "only the home changed: " + M3aArena.duty(ulf));
        expect(a, "ok", key(GuardOrders.unassign(owner, ulf)), "unassign");
        a.check(M3aArena.duty(ulf).home().equals(Optional.of(at(a, spot))), "it goes to the moved home");

        GuardDuty kept = M3aArena.duty(ulf);
        expect(a, "territory.no_floor", answer(box, () -> guardAction(owner, ulf, new GuardAction.MoveHome(spot.above(6)))), "in the air");
        String far = answer(box, () -> guardAction(owner, ulf, new GuardAction.MoveHome(spot.offset(5_000, 0, 0))));
        a.check(far.startsWith("territory."), "far away: " + far);
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        expect(a, "net.no_scroll", answer(box, () -> guardAction(owner, ulf, new GuardAction.MoveHome(spot))), "without a scroll");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        ServerPlayer stranger = holder(a, a.ground(1, 0), false);
        String denied = answer(box(stranger), () -> guardAction(stranger, ulf, new GuardAction.MoveHome(a.ground(4, 4))));
        a.check(!denied.equals("ok") && !denied.equals("none"), "no authority: " + denied);
        a.check(M3aArena.duty(ulf).equals(kept), "refusals changed nothing");
        expect(a, "ok", key(GuardOrders.stay(owner, ulf)), "stay");
        expect(a, "order.home_stay", answer(box, () -> guardAction(owner, ulf, new GuardAction.MoveHome(spot))), "a guard that stays");

        // The repair and the adoption of a settlement leave a moved home alone, also for a guard without any duty.
        Guard fresh = a.guard(a.ground(2, 2), GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L)), false);
        listed(a, fresh, "Rex");
        expect(a, "ok", key(GuardOrders.moveHome(owner, fresh, spot)), "a guard without a duty");
        a.later(40, () -> {
            a.check(M3aArena.duty(fresh).home().equals(Optional.of(at(a, spot))), "the home survives the duty ticks: " + M3aArena.duty(fresh));
            a.finish();
        });
    }

    private static void setHomeLand(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        Guard ulf = member(a, s, a.ground(1, 1), "Ulf");
        BlockPos inside = a.ground(5, 5);
        BlockPos outside = inside.offset(5_000, 0, 0);
        String refused = key(GuardOrders.setHome(owner, ulf, outside));
        a.check(refused.endsWith("spot_outside_land"), "set home outside the claim is refused: " + refused);
        a.check(!M3aArena.duty(ulf).home().equals(Optional.of(at(a, outside))), "the home did not change");
        expect(a, "ok", key(GuardOrders.setHome(owner, ulf, inside)), "set home inside the claim");
        a.check(M3aArena.duty(ulf).home().equals(Optional.of(at(a, inside))), "home inside: " + M3aArena.duty(ulf));
        expect(a, "ok", key(GuardOrders.stay(owner, ulf, outside)), "stay outside the claim stays allowed");
        a.finish();
    }

    // ---- range ------------------------------------------------------------------------------------------------------

    private static void scrollRange(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        List<CustomPacketPayload> box = box(owner);
        Territory t = territory(a, s, owner);
        UUID post = t.posts().get(0).id();
        UUID route = t.routes().getFirst().id();
        Guard ulf = member(a, s, a.ground(0, 0), "Ulf");
        a.check(GarrisonConfig.SCROLL_ORDER_RANGE.get() == 32, "default range");

        owner.setPos(ulf.getX() + 33, ulf.getY(), ulf.getZ());
        for (OrdersAction action : List.of(new OrdersAction.AssignPost(ulf.getUUID(), post), new OrdersAction.AssignArea(ulf.getUUID()),
                new OrdersAction.AssignRoute(ulf.getUUID(), route))) {
            expect(a, "net.scroll_too_far", answer(box, () -> orders(owner, t.id(), action)), "33 blocks away: " + action);
        }
        expect(a, "net.scroll_too_far", answer(box, () -> camp(owner, new CampAction.AssignGuard(ulf.getUUID(), Optional.empty()))), "camp");
        expect(a, "net.scroll_too_far", answer(box, () -> guardAction(owner, ulf, new GuardAction.MoveHome(a.ground(1, 1)))), "home");
        owner.setPos(ulf.getX() + 31.5, ulf.getY(), ulf.getZ());
        expect(a, "ok", answer(box, () -> orders(owner, t.id(), new OrdersAction.AssignRoute(ulf.getUUID(), route))), "31.5 blocks away");

        GarrisonConfig.SCROLL_ORDER_RANGE.set(10);
        a.onRelease(() -> GarrisonConfig.SCROLL_ORDER_RANGE.set(32));
        expect(a, "net.scroll_too_far", answer(box, () -> orders(owner, t.id(), new OrdersAction.AssignPost(ulf.getUUID(), post))), "range 10");
        owner.setPos(ulf.getX() + 9, ulf.getY(), ulf.getZ());
        expect(a, "ok", answer(box, () -> orders(owner, t.id(), new OrdersAction.AssignPost(ulf.getUUID(), post))), "9 blocks away");
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        expect(a, "net.no_scroll", answer(box, () -> orders(owner, t.id(), new OrdersAction.AssignArea(ulf.getUUID()))), "no scroll");
        a.finish();
    }

    /** The click on a horse needs the scroll, and both the guard and the horse in range. */
    private static void mountHorse(M3aArena a) {
        ServerPlayer owner = holder(a, a.ground(0, 0), false);
        List<CustomPacketPayload> box = box(owner);
        Guard ulf = personal(a, owner, a.ground(1, 1), "Ulf");
        Horse horse = EntityTypes.HORSE.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos stand = a.ground(5, 1);
        horse.setPos(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
        horse.setNoAi(true);
        horse.setTamed(true);
        a.level.addFreshEntity(horse);
        a.track(horse);
        GuardAction click = new GuardAction.MountHorse(horse.getUUID());

        expect(a, "order.horse_not_saddled", answer(box, () -> guardAction(owner, ulf, click)), "no saddle");
        horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        expect(a, "net.no_scroll", answer(box, () -> guardAction(owner, ulf, click)), "without a scroll");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        owner.setPos(ulf.getX() - 33, ulf.getY(), ulf.getZ());
        expect(a, "net.scroll_too_far", answer(box, () -> guardAction(owner, ulf, click)), "the guard is too far");
        owner.setPos(ulf.getX() - 30, ulf.getY(), ulf.getZ());
        expect(a, "order.horse_too_far", answer(box, () -> guardAction(owner, ulf, click)), "the horse is too far");
        a.check(DutyState.of(ulf).mountTarget() == null, "refusals start nothing");
        // Farther than the 8 blocks of the guard's own screen.
        owner.setPos(ulf.getX() - 20, ulf.getY(), ulf.getZ());
        expect(a, "ok", answer(box, () -> guardAction(owner, ulf, click)), "20 blocks away");
        a.check(DutyState.of(ulf).mountTarget().horse().equals(horse.getUUID()), "the guard is on its way to that horse");
        a.finish();
    }

    // ---- focus ------------------------------------------------------------------------------------------------------

    private static Optional<GuardFocus> focusOf(List<CustomPacketPayload> box) {
        GuardFocusViewPayload view = last(box, GuardFocusViewPayload.class);
        if (view == null) throw new AssertionError("a focus view was sent");
        return view.focus();
    }

    private static void focus(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        List<CustomPacketPayload> box = box(owner);
        Territory t = territory(a, s, owner);
        Guard ulf = member(a, s, a.ground(1, 1), "Ulf");
        Guard rex = member(a, s, a.ground(1, 2), "Rex");

        select(owner, ulf.getUUID());
        GuardFocus view = focusOf(box).orElseThrow();
        a.check(view.guard().equals(ulf.getUUID()) && view.entityId() == ulf.getId() && view.name().equals("Ulf") && view.orders() != 0
                && view.role() == GuardRole.HOME && view.assignment().home().isPresent()
                && view.homeRadius() == GarrisonConfig.HOME_RADIUS.get(), "the view of a loaded guard: " + view);

        // Sent on change only.
        box.clear();
        OrdersSync.sync(owner);
        a.check(last(box, GuardFocusViewPayload.class) == null, "nothing changed, nothing sent");
        orders(owner, t.id(), new OrdersAction.AssignPost(ulf.getUUID(), t.posts().get(0).id()));
        view = focusOf(box).orElseThrow();
        a.check(view.role() == GuardRole.POST && view.territory().equals(Optional.of(t.id()))
                && view.assignment().post().equals(Optional.of(t.posts().get(0).id())), "the order is shown at once: " + view);

        // Unloaded: still selected, from the roster.
        unload(ulf);
        OrdersSync.sync(owner);
        view = focusOf(box).orElseThrow();
        a.check(!view.loaded() && view.role() == GuardRole.POST && view.orders() != 0, "an unloaded guard: " + view);
        a.data().removeRoster(ulf.getUUID());
        OrdersSync.sync(owner);
        a.check(focusOf(box).isEmpty(), "gone from the roster: cleared");

        // Authority lost, scroll put away, deselected.
        select(owner, rex.getUUID());
        a.check(focusOf(box).isPresent(), "selected");
        rex.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED);
        OrdersSync.sync(owner);
        a.check(focusOf(box).isEmpty(), "released: cleared");
        Guard bob = member(a, s, a.ground(2, 2), "Bob");
        select(owner, bob.getUUID());
        a.check(focusOf(box).isPresent(), "selected");
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        OrdersSync.sync(owner);
        a.check(focusOf(box).isEmpty(), "no scroll: cleared");
        expect(a, "net.no_scroll", answer(box, () -> select(owner, bob.getUUID())), "no scroll in hand");
        owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        select(owner, bob.getUUID());
        a.check(focusOf(box).isPresent(), "the off hand counts");
        select(owner, null);
        a.check(focusOf(box).isEmpty(), "deselected");

        // Foreign and unknown guards look the same, and end an older selection.
        ServerPlayer stranger = holder(a, a.ground(0, 1), true);
        List<CustomPacketPayload> strangerBox = box(stranger);
        Guard theirs = personal(a, owner, a.ground(3, 3), "Eve");
        Guard own = personal(a, stranger, a.ground(3, 2), "Ann");
        select(stranger, own.getUUID());
        a.check(focusOf(strangerBox).isPresent(), "their own guard");
        expect(a, "net.no_orders", answer(strangerBox, () -> select(stranger, theirs.getUUID())), "a foreign guard");
        a.check(focusOf(strangerBox).isEmpty(), "and no view");
        expect(a, "net.no_orders", answer(strangerBox, () -> select(stranger, UUID.randomUUID())), "an unknown guard");
        unload(theirs);
        expect(a, "net.no_orders", answer(strangerBox, () -> select(stranger, theirs.getUUID())), "a foreign unloaded guard");

        // Killed: cleared by the poll, without any call.
        select(stranger, own.getUUID());
        own.kill(a.level);
        OrdersSync.sync(stranger);
        a.check(focusOf(strangerBox).isEmpty(), "dead: cleared");
        a.finish();
    }

    private static void followers(M3aArena a) {
        ServerPlayer owner = holder(a, a.ground(0, 0), false);
        List<CustomPacketPayload> box = box(owner);
        Guard ulf = personal(a, owner, a.ground(1, 1), "Ulf");
        Guard rex = personal(a, owner, a.ground(1, 2), "Rex");
        expect(a, "ok", key(GuardOrders.follow(owner, ulf)), "follow");
        FollowersSync.refresh(a.level.getServer());
        a.check(new FollowersPayload(List.of(ulf.getId())).equals(last(box, FollowersPayload.class)), "one follower: " + box);
        box.clear();
        FollowersSync.refresh(a.level.getServer());
        a.check(last(box, FollowersPayload.class) == null, "sent on change only");
        expect(a, "ok", key(GuardOrders.follow(owner, rex)), "follow");
        // The server's own check finds it.
        a.later(15, () -> {
            FollowersPayload two = last(box, FollowersPayload.class);
            a.check(two != null && two.guards().size() == 2, "both followers: " + two);
            expect(a, "ok", key(GuardOrders.stay(owner, ulf)), "stay");
            rex.discard();
            FollowersSync.refresh(a.level.getServer());
            a.check(new FollowersPayload(List.of()).equals(last(box, FollowersPayload.class)), "nobody follows any more");
            a.finish();
        });
    }

    // ---- numbers ----------------------------------------------------------------------------------------------------

    private static void numbers(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        Territory t = territory(a, s, owner);
        Guard first = member(a, s, a.ground(1, 1), "Ulf");
        a.check(a.data().guardNumber(first.getUUID()) == 0, "one Ulf has no number");
        Guard second = member(a, s, a.ground(1, 2), "Ulf");
        a.check(a.data().guardNumber(first.getUUID()) == 1 && a.data().guardNumber(second.getUUID()) == 2, "numbered in order");
        a.check(second.getCustomName().getString().equals("Ulf"), "the name itself stays");
        expect(a, "ok", key(post(owner, second, t, 0)), "post");
        // The scroll holder is told the numbers of the guards within reach that it may order.
        List<CustomPacketPayload> box = box(owner);
        ServerPlayer stranger = holder(a, a.ground(0, 1), false);
        List<CustomPacketPayload> strangerBox = box(stranger);
        OrdersSync.sync(owner);
        OrdersSync.sync(stranger);
        a.check(new GuardNumbersPayload(Map.of(first.getId(), 1, second.getId(), 2)).equals(last(box, GuardNumbersPayload.class)), "numbers for the scroll: " + box);
        a.check(last(strangerBox, GuardNumbersPayload.class) == null, "none without authority");
        box.clear();
        OrdersSync.sync(owner);
        a.check(last(box, GuardNumbersPayload.class) == null, "sent on change only");
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        OrdersSync.sync(owner);
        a.check(new GuardNumbersPayload(Map.of()).equals(last(box, GuardNumbersPayload.class)), "none without a scroll");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        GuardOrders.Result taken = post(owner, first, t, 0);
        a.check(taken.refusal().getContents() instanceof TranslatableContents c && List.of(c.getArgs()).equals(List.of("Ulf #2")),
                "refusals name it with its number: " + taken.refusal());

        unload(first);
        BoardSnapshot board = SnapshotFactory.board(owner, a.level, s);
        a.check(board.guards().stream().anyMatch(g -> g.entityId() == second.getId() && g.status().assignment().number() == 2
                && g.status().guard().equals(second.getUUID()) && g.status().assignment().post().isPresent()), "loaded row");
        a.check(board.members().unloaded().stream().anyMatch(r -> r.guard().equals(first.getUUID()) && r.assignment().number() == 1
                && r.assignment().home().isPresent()), "unloaded row: " + board.members());

        // Save and load the whole world data.
        var saved = GarrisonData.CODEC.encodeStart(NbtOps.INSTANCE, a.data()).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        a.check(back.guardNumber(first.getUUID()) == 1 && back.guardNumber(second.getUUID()) == 2, "numbers survive a restart");
        a.check(back.rosterEntry(second.getUUID()).orElseThrow().post().equals(Optional.of(t.posts().get(0).id())), "the post too");

        a.data().removeRoster(first.getUUID());
        a.check(a.data().guardNumber(second.getUUID()) == 2, "never reshuffled");
        expect(a, "ok", key(GuardOrders.rename(owner, second, "Rex")), "rename");
        a.check(a.data().guardNumber(second.getUUID()) == 0, "a rename drops the number");
        a.finish();
    }

    // ---- focus lifetime and the home's dimension ------------------------------------------------------------------

    /** Logging out forgets the selection: a later change of the guard reaches nobody. Posts the real logout event. */
    private static void focusLogout(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        List<CustomPacketPayload> box = box(owner);
        Territory t = territory(a, s, owner);
        Guard ulf = member(a, s, a.ground(1, 1), "Ulf");
        select(owner, ulf.getUUID());
        a.check(focusOf(box).isPresent(), "selected");
        box.clear();
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        orders(owner, t.id(), new OrdersAction.AssignPost(ulf.getUUID(), t.posts().get(0).id()));
        OrdersSync.sync(owner);
        a.check(M3aArena.duty(ulf).role() == GuardRole.POST, "the order itself went through");
        a.check(last(box, GuardFocusViewPayload.class) == null, "nothing about the guard is sent after the logout: " + box);
        a.finish();
    }

    /** A dimension change ends the selection and tells the client so. */
    private static void focusDimension(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        List<CustomPacketPayload> box = box(owner);
        Territory t = territory(a, s, owner);
        Guard ulf = member(a, s, a.ground(1, 1), "Ulf");
        select(owner, ulf.getUUID());
        a.check(focusOf(box).isPresent(), "selected");
        box.clear();
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerChangedDimensionEvent(owner, Level.OVERWORLD, Level.NETHER));
        a.check(focusOf(box).isEmpty(), "the client is told to drop it");
        box.clear();
        orders(owner, t.id(), new OrdersAction.AssignPost(ulf.getUUID(), t.posts().get(0).id()));
        OrdersSync.sync(owner);
        a.check(last(box, GuardFocusViewPayload.class) == null, "and it stays dropped: " + box);
        a.finish();
    }

    /** A member of a settlement in another dimension cannot get its home moved here. */
    private static void homeDimension(M3aArena a) {
        Settlement far = a.data().registerSettlement(SettlementKind.BOARD, Level.NETHER, a.ground(0, 0));
        a.onRelease(() -> a.data().removeSettlement(far.id()));
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        List<CustomPacketPayload> box = box(owner);
        Guard ulf = member(a, far, a.ground(1, 1), "Ulf");
        GuardDuty before = M3aArena.duty(ulf);
        expect(a, "order.home_dimension", answer(box, () -> guardAction(owner, ulf, new GuardAction.MoveHome(a.ground(3, 3)))), "over the packet");
        a.check(M3aArena.duty(ulf).equals(before), "nothing changed");
        a.finish();
    }

    // ---- review fixes (M3-R2) ---------------------------------------------------------------------------------------

    private static void setHome(Guard guard, GlobalPos home) {
        guard.setData(ModAttachments.GUARD_DUTY, M3aArena.duty(guard).withHome(Optional.of(home)));
    }

    private static void campStaleHome(M3aArena a) {
        ServerPlayer owner = holder(a, a.ground(0, 0), false);
        expect(a, "ok", key(CampService.setUp(owner)), "set up");
        Camp camp = a.data().camp(owner.getUUID()).orElseThrow();
        GlobalPos centre = camp.centre();
        GlobalPos gone = GlobalPos.of(centre.dimension(), centre.pos().offset(5_000, 0, 0));
        GlobalPos moved = GlobalPos.of(centre.dimension(), centre.pos().offset(6, 0, 3));
        Guard stale = personal(a, owner, a.ground(1, 1), "Ulf");
        Guard near = personal(a, owner, a.ground(1, 2), "Rex");
        Guard staleBreak = personal(a, owner, a.ground(2, 1), "Ida");
        Guard nearBreak = personal(a, owner, a.ground(2, 2), "Bob");
        for (Guard g : List.of(stale, near, staleBreak, nearBreak)) {
            expect(a, "ok", key(GuardOrders.assignCamp(owner, g, Optional.empty())), "camp");
        }

        // The camp guard is on a camp role, its stored home is that of a camp that is gone.
        setHome(stale, gone);
        setHome(near, moved);
        expect(a, "ok", key(GuardOrders.assignCamp(owner, stale, Optional.empty())), "reassign");
        expect(a, "ok", key(GuardOrders.assignCamp(owner, near, Optional.empty())), "reassign");
        a.check(M3aArena.duty(stale).home().equals(Optional.of(centre)), "a home out of range gives way to the centre: " + M3aArena.duty(stale));
        a.check(M3aArena.duty(near).home().equals(Optional.of(moved)), "a moved home near the camp survives: " + M3aArena.duty(near));

        // Breaking without a reassign.
        setHome(staleBreak, gone);
        setHome(nearBreak, moved);
        expect(a, "ok", key(CampService.breakCamp(owner)), "break");
        GuardDuty s = M3aArena.duty(staleBreak);
        GuardDuty n = M3aArena.duty(nearBreak);
        a.check(s.role() == GuardRole.HOME && s.home().equals(Optional.of(centre)), "break: out of range goes to the old centre: " + s);
        a.check(n.role() == GuardRole.HOME && n.home().equals(Optional.of(moved)), "break: the moved home survives: " + n);
        a.check(M3aArena.duty(near).home().equals(Optional.of(moved)), "break: the other guard keeps its moved home too");
        a.finish();
    }

    private static void doubledPost(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = holder(a, a.ground(0, 0), true);
        Territory t = territory(a, s, owner);
        UUID gate = t.posts().get(0).id();
        Guard ulf = member(a, s, a.ground(1, 1), "Ulf");
        Guard ida = member(a, s, a.ground(1, 2), "Ida");
        Guard rex = member(a, s, a.ground(2, 1), "Rex");
        // An old world: two guards on one post.
        for (Guard g : List.of(ulf, ida)) {
            g.setData(ModAttachments.GUARD_DUTY, M3aArena.duty(g).withRole(GuardRole.POST)
                    .withTerritoryId(Optional.of(t.id())).withPostId(Optional.of(gate)));
            Rosters.update(g);
        }
        expect(a, "ok", key(post(owner, ulf, t, 0)), "the first holder is ordered to its post again");
        expect(a, "ok", key(post(owner, ida, t, 0)), "so is the second");
        expect(a, "order.post_taken", key(post(owner, rex, t, 0)), "a third guard is refused");
        a.check(M3aArena.duty(rex).role() == GuardRole.HOME, "the refusal changes nothing");

        // The same on a camp post.
        ServerPlayer camper = holder(a, a.ground(4, 0), false);
        expect(a, "ok", key(CampService.setUp(camper)), "set up");
        expect(a, "ok", key(CampService.addPost(camper, a.ground(7, 3), "")), "camp post");
        Optional<UUID> cp = Optional.of(a.data().camp(camper.getUUID()).orElseThrow().posts().getFirst().id());
        Guard bob = personal(a, camper, a.ground(5, 1), "Bob");
        Guard eve = personal(a, camper, a.ground(5, 2), "Eve");
        Guard max = personal(a, camper, a.ground(6, 1), "Max");
        for (Guard g : List.of(bob, eve)) {
            g.setData(ModAttachments.GUARD_DUTY, M3aArena.duty(g).withRole(GuardRole.CAMP_POST).withPostId(cp));
            Rosters.update(g);
        }
        expect(a, "ok", key(GuardOrders.assignCamp(camper, bob, cp)), "camp: first holder again");
        expect(a, "ok", key(GuardOrders.assignCamp(camper, eve, cp)), "camp: second holder again");
        expect(a, "order.post_taken", key(GuardOrders.assignCamp(camper, max, cp)), "camp: a third is refused");
        a.finish();
    }
}
