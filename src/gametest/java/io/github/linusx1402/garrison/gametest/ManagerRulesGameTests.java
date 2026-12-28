package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.command.Gates;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.OfflineUnassign;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.GuardScreens;
import io.github.linusx1402.garrison.network.OrdersTerritoryPayload;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Review fixes of the settlement ownership branch: in an OWNED settlement the scroll, the guard screen, the gear menu, the
 * offline unassign, the follow check and the bell all follow the manager rule (owner or whitelisted, no rank needed;
 * blacklisted and strangers get nothing). Every player and settlement is made by the test; nothing relies on global names.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ManagerRulesGameTests {
    private static final int Z = -150_000;
    private static final int MAINHAND = 4;

    private ManagerRulesGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "manager_scroll_payload", 100, -90_000, Z, ManagerRulesGameTests::scrollPayload);
        M3aArena.register(event, "manager_guard_screen_territories", 100, -92_000, Z, ManagerRulesGameTests::guardScreenTerritories);
        M3aArena.register(event, "manager_gear_menu_revoked", 100, -94_000, Z, ManagerRulesGameTests::gearMenuRevoked);
        M3aArena.register(event, "manager_unassign_offline", 100, -96_000, Z, ManagerRulesGameTests::unassignOffline);
        M3aArena.register(event, "manager_follow_revoked", 100, -98_000, Z, ManagerRulesGameTests::followRevoked);
        M3aArena.register(event, "manager_bell_moved_in_guard", 100, -100_000, Z, ManagerRulesGameTests::bell);
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static Settlement settlement(M3aArena a, UUID owner) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0), 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        a.data().setAccess(s.id(), a.data().access(s.id()).withOwner(Optional.of(owner)));
        return s;
    }

    private static Territory territory(M3aArena a, Settlement s) {
        Territory t = Territory.create(UUID.randomUUID(), "T" + UUID.randomUUID().toString().substring(0, 6), s.id());
        a.data().putTerritory(t);
        a.onRelease(() -> a.data().removeTerritory(t.id()));
        return t;
    }

    private static ServerPlayer player(M3aArena a, boolean rank) {
        return a.player(a.ground(1, 1), rank);
    }

    private static void whitelist(M3aArena a, Settlement s, ServerPlayer p) {
        a.data().setAccess(s.id(), a.data().access(s.id()).withWhitelisted(p.getUUID()));
    }

    private static void blacklist(M3aArena a, Settlement s, ServerPlayer p) {
        a.data().setAccess(s.id(), a.data().access(s.id()).withBlacklisted(p.getUUID()));
    }

    private static void unlist(M3aArena a, Settlement s, ServerPlayer p) {
        a.data().setAccess(s.id(), a.data().access(s.id()).without(p.getUUID()));
    }

    /** A guard another player moved into {@code s}. */
    private static Guard movedIn(M3aArena a, Settlement s, UUID mover, BlockPos pos) {
        return a.guard(pos, GuardDuty.UNASSIGNED.withCommander(Optional.of(mover)).withMembership(Membership.NONE.joined(s.id(), 1L)), true);
    }

    private static void scroll(ServerPlayer p, Territory t) {
        ItemStack stack = new ItemStack(ModItems.ORDERS_SCROLL.get());
        stack.set(ModDataComponents.ACTIVE_TERRITORY.get(), t.id());
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
    }

    private static boolean sees(ServerPlayer p, Territory t) {
        OrdersTerritoryPayload payload = SnapshotFactory.orders(p);
        return payload.territories().stream().anyMatch(x -> x.id().equals(t.id()));
    }

    private static boolean rideCheckShows(M3aArena a, ServerPlayer p, Settlement s) {
        return ServerHandlers.scrollShows(p, a.data(), s);
    }

    // ---- tests ----------------------------------------------------------------------------------------------

    /** Missing tests 1: the scroll payload and the ride check in an owned settlement. */
    private static void scrollPayload(M3aArena a) {
        ServerPlayer owner = player(a, true);
        Settlement s = settlement(a, owner.getUUID());
        Territory t = territory(a, s);
        ServerPlayer rankless = player(a, false);
        ServerPlayer stranger = player(a, true);
        ServerPlayer banned = player(a, true);
        whitelist(a, s, rankless);
        blacklist(a, s, banned);
        for (ServerPlayer p : new ServerPlayer[] {owner, rankless, stranger, banned}) scroll(p, t);

        a.check(sees(owner, t), "the owner's scroll shows the territories");
        a.check(sees(rankless, t), "a whitelisted player without the rank gets the territories");
        a.check(!sees(stranger, t), "a commander who is not a manager gets none");
        a.check(!sees(banned, t), "a blacklisted commander gets none");
        a.check(rideCheckShows(a, rankless, s), "the ride check works for the rankless whitelisted player");
        a.check(rideCheckShows(a, owner, s), "the ride check works for the owner");
        a.check(!rideCheckShows(a, stranger, s), "the ride check is refused to a stranger");
        a.check(!rideCheckShows(a, banned, s), "the ride check is refused to a blacklisted commander");
        // Revoked later: the next poll shows nothing.
        unlist(a, s, rankless);
        a.check(!sees(rankless, t), "after un-whitelisting the view is empty");
        a.finish();
    }

    /** Missing tests 2: the guard screen carries the territories only for a viewer who may assign the guard. */
    private static void guardScreenTerritories(M3aArena a) {
        ServerPlayer owner = player(a, true);
        Settlement s = settlement(a, owner.getUUID());
        territory(a, s);
        Guard guard = movedIn(a, s, owner.getUUID(), a.ground(3, 2));
        ServerPlayer manager = player(a, false);
        ServerPlayer stranger = player(a, true);
        ServerPlayer banned = player(a, true);
        whitelist(a, s, manager);
        blacklist(a, s, banned);

        a.check(!SnapshotFactory.orders(manager, guard).territories().isEmpty(), "a whitelisted manager gets the territories");
        a.check(SnapshotFactory.orders(stranger, guard).territories().isEmpty(), "a stranger gets none");
        a.check(SnapshotFactory.orders(banned, guard).territories().isEmpty(), "a blacklisted player gets none");
        a.finish();
    }

    /** Missing tests 3: an open gear menu stops working once the viewer loses the right. */
    private static void gearMenuRevoked(M3aArena a) {
        ServerPlayer owner = player(a, true);
        Settlement s = settlement(a, owner.getUUID());
        Guard guard = movedIn(a, s, owner.getUUID(), a.ground(3, 2));
        ServerPlayer manager = player(a, false);
        ServerPlayer other = player(a, false);
        whitelist(a, s, manager);
        whitelist(a, s, other);

        for (int round = 0; round < 2; round++) {
            ServerPlayer viewer = round == 0 ? manager : other;
            // Without a listener a mock player never gets the menu (GuardScreens.open).
            GarrisonNetwork.intercept(viewer.getUUID(), payload -> {});
            GuardScreens.open(viewer, guard);
            a.check(viewer.containerMenu instanceof GuardMenu, "the gear menu opens for the whitelisted player (round " + round + ")");
            if (!(viewer.containerMenu instanceof GuardMenu menu)) break;
            if (round == 0) unlist(a, s, viewer);
            else blacklist(a, s, viewer);
            viewer.containerMenu.setCarried(new ItemStack(Items.DIAMOND_SWORD));
            menu.clicked(MAINHAND, 0, ContainerInput.PICKUP, viewer);
            a.check(guard.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty(),
                    (round == 0 ? "un-whitelisted" : "blacklisted") + ": the click puts nothing on the guard");
        }
        a.finish();
    }

    /** Missing tests 4: UnassignOffline in an owned settlement. */
    private static void unassignOffline(M3aArena a) {
        ServerPlayer owner = player(a, true);
        Settlement s = settlement(a, owner.getUUID());
        ServerPlayer mover = player(a, true); // moved the guard in, is not a manager
        ServerPlayer manager = player(a, false);
        ServerPlayer stranger = player(a, true);
        whitelist(a, s, manager);

        UUID id = UUID.randomUUID();
        a.data().putRoster(new RosterEntry(id, "", Optional.of(mover.getUUID()), Optional.of(s.id()), GuardRole.POST,
                Optional.of(UUID.randomUUID()), GlobalPos.of(a.level.dimension(), a.ground(4, 4)), 0L, 10L, false, false, Optional.empty(),
                Optional.of(UUID.randomUUID()), Optional.empty(), Optional.of(GlobalPos.of(s.dimension(), s.center()))));
        a.onRelease(() -> {
            a.data().removeRoster(id);
            a.data().removePendingUnassign(id);
        });

        GuardOrders.Result strangerResult = OfflineUnassign.apply(stranger, id);
        a.check(!strangerResult.success(), "a stranger is refused");
        GuardOrders.Result moverResult = OfflineUnassign.apply(mover, id);
        a.check(!moverResult.success(), "the guard's own non-manager is refused");
        a.check(a.data().rosterEntry(id).map(e -> e.role() == GuardRole.POST).orElse(false), "nothing changed after the refusals");
        GuardOrders.Result managerResult = OfflineUnassign.apply(manager, id);
        a.check(managerResult.success(), "the whitelisted manager may unassign it");
        a.check(a.data().rosterEntry(id).map(e -> e.role() == GuardRole.HOME).orElse(false), "the roster says HOME");
        a.finish();
    }

    /** Missing tests 5: a member guard that follows a manager stops after the manager loses the right. */
    private static void followRevoked(M3aArena a) {
        ServerPlayer owner = player(a, true);
        Settlement s = settlement(a, owner.getUUID());
        ServerPlayer manager = player(a, false);
        ServerPlayer manager2 = player(a, true);
        whitelist(a, s, manager);
        whitelist(a, s, manager2);
        Guard first = movedIn(a, s, owner.getUUID(), a.ground(3, 2));
        Guard second = movedIn(a, s, owner.getUUID(), a.ground(-3, 2));
        for (Guard g : new Guard[] {first, second}) {
            ServerPlayer leader = g == first ? manager : manager2;
            g.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY, M3aArena.duty(g).withLeader(Optional.of(leader.getUUID())));
            g.setFollowing(true);
        }
        DutyState.endRevokedFollow(first, a.data());
        DutyState.endRevokedFollow(second, a.data());
        a.check(first.isFollowing() && second.isFollowing(), "both keep following while their leaders manage");

        unlist(a, s, manager);
        blacklist(a, s, manager2);
        DutyState.endRevokedFollow(first, a.data());
        DutyState.endRevokedFollow(second, a.data());
        a.check(!first.isFollowing(), "stopped after the leader was un-whitelisted");
        a.check(!second.isFollowing(), "stopped after the leader was blacklisted");
        a.finish();
    }

    /** Missing tests 6 (decision 10): the bell calls a moved-in guard for whoever manages it, and for nobody else. */
    private static void bell(M3aArena a) {
        ServerPlayer owner = player(a, true);
        Settlement s = settlement(a, owner.getUUID());
        Guard guard = movedIn(a, s, owner.getUUID(), a.ground(3, 2));
        ServerPlayer manager = player(a, false);
        ServerPlayer stranger = player(a, true);
        ServerPlayer banned = player(a, true);
        whitelist(a, s, manager);
        blacklist(a, s, banned);

        a.check(!Gates.bellMayFollow(stranger, guard, false), "a stranger's bell does nothing");
        a.check(!Gates.bellMayFollow(banned, guard, false), "a blacklisted player's bell does nothing");
        a.check(Gates.bellMayFollow(manager, guard, false), "a manager's bell calls a guard another player moved in");
        a.check(Gates.bellMayFollow(owner, guard, false), "the owner's bell does too");
        a.finish();
    }
}
