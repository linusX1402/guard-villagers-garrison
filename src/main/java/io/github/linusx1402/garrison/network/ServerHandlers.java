package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.block.BoardResolution;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.CampService;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Moving;
import io.github.linusx1402.garrison.command.PersonalService;
import io.github.linusx1402.garrison.command.PostHolders;
import io.github.linusx1402.garrison.command.Recruiting;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.command.TrustService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.reputation.ReputationService;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The server side of every C2S payload. The client decides nothing: each handler re-checks that the sender is a
 * live player, within the rate limit, close enough to the board or guard, in the same level, and owns the
 * target, before it calls a service that checks authority and limits again. A refusal sends one
 * {@link ActionResultPayload} with a translatable reason and changes nothing.
 *
 * <p>Public entry points take the player directly so tests can call them; the registered handlers only unwrap it.
 */
public final class ServerHandlers {
    /** A burst of 30 actions, then 10 per second. */
    private static final RateLimiter LIMITER = new RateLimiter(30, 0.5);
    /** The Personal Guards screen refreshes itself: a burst of 4, then about one per second. A limited refresh is dropped silently. */
    private static final RateLimiter REFRESH_LIMITER = new RateLimiter(4, 0.05);

    private ServerHandlers() {}

    static Component reason(String key) {
        return Component.translatable("message.guardvillagersgarrison.net." + key);
    }

    static Component reason(String key, Object... args) {
        return Component.translatable("message.guardvillagersgarrison.net." + key, args);
    }

    /**
     * The Guard Orders view goes to a player who may give the guard at least one order, or who is offered to recruit it
     * (also greyed out, so a player without the rank sees what recruiting needs).
     */
    private static boolean mayView(ServerPlayer player, Guard guard) {
        return Authority.allowed(player, guard) != 0 || Recruiting.offered(player, guard);
    }

    static void forget(UUID player) {
        LIMITER.forget(player);
        REFRESH_LIMITER.forget(player);
    }

    // ---- board ----------------------------------------------------------------------------------------------

    /** Called by the board block: the snapshot goes out, and the client opens its screen. An unanswered board asks first. */
    public static void openBoard(ServerPlayer player, BlockPos pos) {
        if (!admit(player)) return;
        BoardAccess access = BoardAccess.resolve(player, pos, true);
        if (access.prompt() != null) {
            sendPrompt(player, pos, access.prompt());
            return;
        }
        if (access.refusal() != null) {
            send(player, false, access.refusal());
            return;
        }
        showBoard(player, access.level(), pos, access.settlement());
    }

    private static void showBoard(ServerPlayer player, ServerLevel level, BlockPos pos, Settlement settlement) {
        io.github.linusx1402.garrison.settlement.SettlementNaming.refresh(level.getServer(), settlement);
        GarrisonNetwork.send(player, new BoardViewPayload(pos, SnapshotFactory.board(player, level, settlement, pos), true));
        OrdersSync.trackBoard(player, pos, settlement.id());
    }

    /** The join-or-found question for the board at {@code pos}. Nothing is saved: the question is derived. */
    public static void sendPrompt(ServerPlayer player, BlockPos pos, BoardResolution.Prompt prompt) {
        String name = GarrisonData.get(player.level().getServer()).name(prompt.candidate().id());
        GarrisonNetwork.send(player, new BoardPromptPayload(pos.immutable(), prompt.candidate().id(), name, prompt.distance()));
    }

    /**
     * The answer to the board prompt. Anyone who may use the board answers (no rank, as founding with a board needs
     * none). The question must still stand with the same candidate; a board answered meanwhile just opens.
     */
    public static void onPromptAnswer(Player sender, BoardPromptAnswerPayload payload) {
        if (!(sender instanceof ServerPlayer player) || !admit(player)) return;
        BlockPos pos = payload.board();
        String problem = BoardAccess.problem(player, pos);
        if (problem != null) {
            send(player, false, reason(problem));
            return;
        }
        ServerLevel level = (ServerLevel) player.level();
        Settlement settlement;
        switch (GarrisonBoardBlock.resolve(level, pos, true)) {
            case BoardResolution.Bound b -> settlement = b.settlement();
            case BoardResolution.Prompt p when !p.candidate().id().equals(payload.candidate()) -> {
                send(player, false, reason("prompt_stale"));
                sendPrompt(player, pos, p);
                return;
            }
            case BoardResolution.Prompt p -> {
                if (payload.join()) {
                    GarrisonData.get(level.getServer()).bind(level.dimension(), pos, p.candidate().id());
                    settlement = p.candidate();
                } else {
                    // May overlap the candidate's radius; settlementAt gives each position to the nearest centre.
                    settlement = GarrisonBoardBlock.found(level, pos);
                }
            }
            case BoardResolution.Unbound u -> {
                // Cannot happen with mayFound; refuse rather than guess.
                send(player, false, reason("board_unbound"));
                return;
            }
        }
        showBoard(player, level, pos, settlement);
    }

    public static void onBoardAction(Player sender, BoardActionPayload payload) {
        if (!(sender instanceof ServerPlayer player) || !admit(player)) return;
        // Refresh only reads; every other board action is player-driven and may found (DECISIONS.md, Settlements).
        // A stale dissolve must never found a new settlement on an unbound board, so it reads only.
        boolean mayFound = !(payload.action() instanceof BoardAction.Refresh || payload.action() instanceof BoardAction.DissolveSettlement);
        BoardAccess access = BoardAccess.resolve(player, payload.boardPos(), mayFound);
        if (access.refusal() != null) {
            send(player, false, access.refusal());
            return;
        }
        ServerLevel level = access.level();
        Settlement settlement = access.settlement();
        boolean refresh = payload.action() instanceof BoardAction.Refresh;
        // The sender has this board open by definition: make sure a dissolve closes their screen too.
        if (payload.action() instanceof BoardAction.DissolveSettlement) OrdersSync.trackBoard(player, payload.boardPos(), settlement.id());
        // The dissolve's success line with its outcome counts (set by the dissolve case only).
        Component[] dissolved = {null};
        GuardOrders.Result result = switch (payload.action()) {
            case BoardAction.ConfirmRank x -> ReputationService.confirmRank(player)
                    ? GuardOrders.Result.OK : new GuardOrders.Result(reason("rank_not_ready"));
            case BoardAction.CreateTerritory a -> TerritoryService.create(player, settlement, a.name()).result();
            case BoardAction.RenameTerritory a -> ownTerritory(level, settlement, a.territory())
                    .orElseGet(() -> TerritoryService.rename(player, a.territory(), a.name()));
            case BoardAction.DeleteTerritory a -> ownTerritory(level, settlement, a.territory())
                    .orElseGet(() -> TerritoryService.delete(player, a.territory()));
            case BoardAction.SelectTerritory a -> ownTerritory(level, settlement, a.territory())
                    .orElseGet(() -> TerritoryService.select(player, a.territory()));
            case BoardAction.AddTrust a -> TrustService.add(player, a.name());
            case BoardAction.RemoveTrust a -> TrustService.remove(player, a.player());
            case BoardAction.RenameSettlement a -> io.github.linusx1402.garrison.command.SettlementService.rename(player, settlement, a.name());
            case BoardAction.DissolveSettlement a -> io.github.linusx1402.garrison.command.SettlementService.dissolve(player, settlement, a.settlement(),
                    d -> dissolved[0] = io.github.linusx1402.garrison.command.SettlementService.doneMessage(d));
            case BoardAction.MoveIn a -> boardGuard(level, a.entityId()).map(g -> Moving.moveIn(player, g, level, payload.boardPos(), settlement))
                    .orElseGet(() -> new GuardOrders.Result(reason("unknown_guard")));
            case BoardAction.MoveOut a -> boardGuard(level, a.entityId()).map(g -> Moving.moveOut(player, g, level, settlement))
                    .orElseGet(() -> new GuardOrders.Result(reason("unknown_guard")));
            case BoardAction.Refresh a -> GuardOrders.Result.OK;
        };
        if (!refresh) {
            if (result.success() && payload.action() instanceof BoardAction.MoveIn) send(player, true, reason("moved_in"));
            else if (result.success() && payload.action() instanceof BoardAction.MoveOut) send(player, true, reason("moved_out"));
            else if (result.success() && dissolved[0] != null) send(player, true, dissolved[0]);
            else send(player, result);
        }
        if (result.success() && payload.action() instanceof BoardAction.DissolveSettlement) return; // the settlement is gone: its views were closed
        if (result.success() && !refresh) OrdersSync.refreshAll(level.getServer());
        GarrisonNetwork.send(player, new BoardViewPayload(payload.boardPos(), SnapshotFactory.board(player, level, settlement, payload.boardPos()), false));
        OrdersSync.trackBoard(player, payload.boardPos(), settlement.id());
        if (result.success() && !refresh) OrdersSync.pushViews(level.getServer(), settlement.id(), -1, player);
    }

    /** A live guard with this entity id in the board's level; a guard elsewhere does not exist here. */
    private static Optional<Guard> boardGuard(ServerLevel level, int entityId) {
        return level.getEntity(entityId) instanceof Guard guard && guard.isAlive() && !guard.isRemoved() ? Optional.of(guard) : Optional.empty();
    }

    /** Empty when the territory belongs to the board's settlement, else the refusal. */
    private static Optional<GuardOrders.Result> ownTerritory(ServerLevel level, Settlement settlement, UUID id) {
        Optional<Territory> territory = GarrisonData.get(level.getServer()).territory(id);
        if (territory.isEmpty()) return Optional.of(new GuardOrders.Result(reason("unknown_territory")));
        if (!territory.get().settlementId().equals(settlement.id())) return Optional.of(new GuardOrders.Result(reason("foreign_territory")));
        return Optional.empty();
    }

    // ---- guards ---------------------------------------------------------------------------------------------

    public static void onGuardAction(Player sender, GuardActionPayload payload) {
        if (!(sender instanceof ServerPlayer player) || !admit(player)) return;
        // Entities are looked up in the player's own level only: a guard elsewhere simply does not exist here.
        Entity entity = player.level().getEntity(payload.entityId());
        if (!(entity instanceof Guard guard) || !guard.isAlive() || guard.isRemoved()) {
            send(player, false, reason("unknown_guard"));
            return;
        }
        Optional<Settlement> settlement;
        BoardAccess board = null;
        if (payload.action() instanceof GuardAction.MoveHome) {
            GuardOrders.Result scroll = scrollOrder(player, guard);
            if (!scroll.success()) {
                send(player, scroll);
                return;
            }
            settlement = Memberships.actingSettlement(GarrisonData.get(player.level().getServer()), guard);
        } else if (payload.boardPos().isPresent()) {
            board = BoardAccess.resolve(player, payload.boardPos().get(), false);
            if (board.refusal() != null) {
                send(player, false, board.refusal());
                return;
            }
            if (!SnapshotFactory.listedOnBoard(player, board.settlement(), guard)) {
                send(player, false, reason("not_listed"));
                return;
            }
            settlement = Optional.of(board.settlement());
        } else {
            if (player.distanceToSqr(guard) > NetLimits.GUARD_REACH * NetLimits.GUARD_REACH) {
                send(player, false, reason("too_far"));
                return;
            }
            settlement = Memberships.actingSettlement(GarrisonData.get(player.level().getServer()), guard);
        }

        int paid = 0;
        GuardOrders.Result result = switch (payload.action()) {
            case GuardAction.Follow a -> GuardOrders.follow(player, guard);
            case GuardAction.StopFollowing a -> GuardOrders.stopFollowing(player, guard);
            case GuardAction.Stay a -> GuardOrders.stay(player, guard);
            case GuardAction.SetHome a -> GuardOrders.setHome(player, guard);
            case GuardAction.Assign a -> inSettlement(player, settlement, a.territory())
                    .orElseGet(() -> GuardOrders.assign(player, guard, a.territory(), a.role(), a.post(), a.route()));
            case GuardAction.Rename a -> GuardOrders.rename(player, guard, a.name());
            case GuardAction.Release a -> GuardOrders.release(player, guard);
            case GuardAction.Recruit a -> {
                Recruiting.Outcome outcome = Recruiting.recruit(player, guard);
                paid = outcome.paid();
                yield outcome.result();
            }
            case GuardAction.Unassign a -> GuardOrders.unassign(player, guard);
            case GuardAction.MoveHome a -> GuardOrders.moveHome(player, guard, a.pos());
        };
        if (result.success() && payload.action() instanceof GuardAction.Recruit) {
            send(player, true, reason("recruited", paid));
        } else {
            send(player, result);
        }
        if (result.success()) {
            OrdersSync.pushViews(player.level().getServer(), settlement.map(Settlement::id).orElse(null), guard.getId(), player);
            // The scroll views show who is assigned where (and a recruited guard left its settlement).
            OrdersSync.refreshAll(player.level().getServer());
        }
        if (board != null) {
            GarrisonNetwork.send(player, new BoardViewPayload(payload.boardPos().get(),
                    SnapshotFactory.board(player, board.level(), board.settlement(), payload.boardPos().get()), false));
            OrdersSync.trackBoard(player, payload.boardPos().get(), board.settlement().id());
        } else if (mayView(player, guard)) {
            // The view only goes to someone who could open it; a refused stranger gets the result alone.
            GarrisonNetwork.send(player, new GuardOrdersViewPayload(SnapshotFactory.orders(player, guard), false));
            OrdersSync.trackGuard(player, guard);
        }
    }

    /**
     * Empty when the territory belongs to the settlement the action is tied to: the board's, or the guard's acting
     * settlement (its member settlement). A guard without one (a non-member off the board) is left to {@link GuardOrders#assign},
     * which refuses it with {@code order.not_member} after its other checks. A member of another settlement listed at a board
     * is refused there too ({@code order.other_settlement}).
     */
    private static Optional<GuardOrders.Result> inSettlement(ServerPlayer player, Optional<Settlement> settlement, UUID territoryId) {
        Optional<Territory> territory = GarrisonData.get(player.level().getServer()).territory(territoryId);
        if (territory.isEmpty()) return Optional.of(new GuardOrders.Result(reason("unknown_territory")));
        if (settlement.isEmpty()) return Optional.empty();
        if (!territory.get().settlementId().equals(settlement.get().id())) {
            return Optional.of(new GuardOrders.Result(reason("foreign_territory")));
        }
        return Optional.empty();
    }

    // ---- orders scroll ----------------------------------------------------------------------------------------------

    public static void onOrdersAction(Player sender, OrdersActionPayload payload) {
        if (!(sender instanceof ServerPlayer player) || !admit(player)) return;
        if (!TerritoryService.holdsOrders(player)) {
            send(player, false, reason("no_scroll"));
            return;
        }
        UUID id = payload.territoryId();
        GuardOrders.Result result = switch (payload.action()) {
            case OrdersAction.AddArea a -> TerritoryService.addArea(player, id, a.area());
            case OrdersAction.RemoveArea a -> TerritoryService.removeArea(player, id, a.area());
            case OrdersAction.AddPost a -> TerritoryService.addPost(player, id, a.pos(), a.name());
            case OrdersAction.RemovePost a -> TerritoryService.removePost(player, id, a.post());
            case OrdersAction.StartRoute a -> TerritoryService.startRoute(player, id, a.name(), a.pos());
            case OrdersAction.InsertRoutePoint a -> TerritoryService.insertRoutePoint(player, id, a.route(), a.after(), a.at(), a.pos());
            case OrdersAction.RemoveRoutePoint a -> TerritoryService.removeRoutePoint(player, id, a.route(), a.index(), a.at());
            case OrdersAction.FinishRoute a -> TerritoryService.finishRoute(player, id, a.route(), a.index(), a.at());
            case OrdersAction.RemoveRoute a -> TerritoryService.removeRoute(player, id, a.route());
            case OrdersAction.RenamePost a -> TerritoryService.renamePost(player, id, a.post(), a.name());
            case OrdersAction.RenameRoute a -> TerritoryService.renameRoute(player, id, a.route(), a.name());
            case OrdersAction.AssignRoute a -> assignRoute(player, id, a.guard(), a.route());
            case OrdersAction.RenameArea a -> TerritoryService.renameArea(player, id, a.area(), a.name());
            case OrdersAction.AssignPost a -> assignPost(player, id, a.guard(), a.post());
            case OrdersAction.AssignArea a -> assignArea(player, id, a.guard());
        };
        send(player, result);
        if (result.success()) OrdersSync.refreshAll(player.level().getServer());
        if (result.success()) {
            OrdersSync.pushViews(player.level().getServer(),
                    GarrisonData.get(player.level().getServer()).territory(id).map(Territory::settlementId).orElse(null), -1, player);
        }
    }

    /** The sender selects a guard with the scroll in their hand (or deselects); {@link GuardFocusSync} answers with its view. */
    public static void onGuardFocus(Player sender, GuardFocusPayload payload) {
        if (!(sender instanceof ServerPlayer player) || !admit(player)) return;
        GuardOrders.Result result = GuardFocusSync.select(player, payload.guard());
        if (!result.success()) send(player, result);
    }

    /**
     * What every order to a guard selected with the scroll needs: a scroll in a hand, and the guard within
     * {@code scrollOrderRange} (not the 8-block guard reach: the player selects a guard, then clicks something far off).
     */
    private static GuardOrders.Result scrollOrder(ServerPlayer player, Guard guard) {
        if (!TerritoryService.holdsOrders(player)) return new GuardOrders.Result(reason("no_scroll"));
        int range = GarrisonConfig.SCROLL_ORDER_RANGE.get();
        if (player.distanceToSqr(guard) > (double) range * range) return new GuardOrders.Result(reason("scroll_too_far", range));
        return GuardOrders.Result.OK;
    }

    /** Gives a scroll order to the guard with this UUID in the player's level, once {@link #scrollOrder} allows it. */
    private static GuardOrders.Result toScrollGuard(ServerPlayer player, UUID guardId, Function<Guard, GuardOrders.Result> order) {
        if (!(player.level().getEntity(guardId) instanceof Guard guard) || !guard.isAlive() || guard.isRemoved()) {
            return new GuardOrders.Result(reason("unknown_guard"));
        }
        GuardOrders.Result scroll = scrollOrder(player, guard);
        return scroll.success() ? order.apply(guard) : scroll;
    }

    /** Like {@link #toScrollGuard}, for a duty in a territory: that must belong to the guard's own settlement. */
    private static GuardOrders.Result toScrollMember(ServerPlayer player, UUID territoryId, UUID guardId, Function<Guard, GuardOrders.Result> order) {
        return toScrollGuard(player, guardId, guard -> inSettlement(player,
                Memberships.actingSettlement(GarrisonData.get(player.level().getServer()), guard), territoryId).orElseGet(() -> order.apply(guard)));
    }

    /** Scroll click on a route point with a guard selected. */
    private static GuardOrders.Result assignRoute(ServerPlayer player, UUID territoryId, UUID guardId, UUID routeId) {
        GuardOrders.Result result = toScrollMember(player, territoryId, guardId, g -> GuardOrders.assignRoute(player, g, territoryId, routeId));
        if (result.success()) assigned(player, "route_assigned", territoryId, t -> t.route(routeId).map(r -> r.name()).orElse(""));
        return result;
    }

    /** Scroll click on a post with a guard selected. */
    private static GuardOrders.Result assignPost(ServerPlayer player, UUID territoryId, UUID guardId, UUID postId) {
        GuardOrders.Result result = toScrollMember(player, territoryId, guardId,
                g -> GuardOrders.assign(player, g, territoryId, GuardRole.POST, Optional.of(postId)));
        if (result.success()) assigned(player, "post_assigned", territoryId, t -> postName(t.posts(), Territory.POST_PREFIX, postId));
        return result;
    }

    /** Scroll click on an area with a guard selected: it guards all areas of the territory. */
    private static GuardOrders.Result assignArea(ServerPlayer player, UUID territoryId, UUID guardId) {
        GuardOrders.Result result = toScrollMember(player, territoryId, guardId,
                g -> GuardOrders.assign(player, g, territoryId, GuardRole.AREA, Optional.empty()));
        if (result.success()) assigned(player, "area_assigned", territoryId, Territory::name);
        return result;
    }

    private static void assigned(ServerPlayer player, String key, UUID territoryId, Function<Territory, String> name) {
        String shown = GarrisonData.get(player.level().getServer()).territory(territoryId).map(name).orElse("");
        player.sendSystemMessage(reason(key, shown), true);
    }

    private static String postName(List<Post> posts, String prefix, UUID postId) {
        for (int i = 0; i < posts.size(); i++) {
            if (posts.get(i).id().equals(postId)) return Territory.shown(prefix, posts.get(i).name(), i);
        }
        return "";
    }

    // ---- camp -------------------------------------------------------------------------------------------------------

    /**
     * A change to the sender's own camp. The camp is looked up by the sender's UUID, never by anything the client sends;
     * {@link CampService} re-checks the live player, the camp, its level, the reach and the config limits. One
     * {@link ActionResultPayload} answers: a success text or the refusal.
     */
    public static void onCampAction(Player sender, CampActionPayload payload) {
        if (!(sender instanceof ServerPlayer player) || !admit(player)) return;
        CampAction action = payload.action();
        GuardOrders.Result result = switch (action) {
            case CampAction.SetUp a -> CampService.setUp(player);
            case CampAction.Break a -> CampService.breakCamp(player);
            case CampAction.SetArea a -> CampService.setArea(player, a.area());
            case CampAction.AddPost a -> CampService.addPost(player, a.pos(), a.name());
            case CampAction.RemovePost a -> CampService.removePost(player, a.post());
            case CampAction.Select a -> CampService.select(player, a.on());
            case CampAction.RenamePost a -> CampService.renamePost(player, a.post(), a.name());
            case CampAction.AssignGuard a -> toScrollGuard(player, a.guard(), g -> CampService.assignOwn(player, g, a.post()));
        };
        if (!result.success()) {
            send(player, result);
            return;
        }
        String done = switch (action) {
            case CampAction.SetUp a -> "set_up";
            case CampAction.Break a -> "broken";
            case CampAction.SetArea a -> "area_set";
            case CampAction.AddPost a -> "post_added";
            case CampAction.RemovePost a -> "post_removed";
            case CampAction.Select a -> a.on() ? "selected" : "deselected";
            case CampAction.RenamePost a -> "post_renamed";
            case CampAction.AssignGuard a -> a.post().isPresent() ? "guard_on_post" : "guard_on_camp";
        };
        send(player, true, Component.translatable("message.guardvillagersgarrison.camp." + done));
        if (action instanceof CampAction.AssignGuard a && player.level().getEntity(a.guard()) instanceof Guard guard) {
            OrdersSync.pushViews(player.level().getServer(), null, guard.getId(), player);
        }
        // Only the owner's scroll shows the camp; a break also clears its now stale selection.
        OrdersSync.sync(player);
    }

    // ---- personal guards screen ---------------------------------------------------------------------------------------

    /**
     * An action of the Personal Guards screen (M4-S4). Every guard is named by UUID and resolved against the sender's own roster
     * by {@link PersonalService}; the services check authority and limits again. {@code Refresh} has its own stricter limiter and
     * is dropped silently when too frequent. One {@link ActionResultPayload} answers every other action; after a success a
     * fresh {@link PersonalViewPayload} follows.
     */
    public static void onPersonalAction(Player sender, PersonalActionPayload payload) {
        if (!(sender instanceof ServerPlayer player)) return;
        PersonalAction action = payload.action();
        if (action instanceof PersonalAction.Refresh) {
            if (!Authority.isActing(player) || !REFRESH_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) return;
            sendPersonalView(player);
            return;
        }
        if (!admit(player)) return;
        PersonalService.Done done = switch (action) {
            case PersonalAction.Refresh a -> new PersonalService.Done(GuardOrders.Result.OK, null);
            case PersonalAction.Follow a -> PersonalService.follow(player, a.guard());
            case PersonalAction.Unfollow a -> PersonalService.unfollow(player, a.guard());
            case PersonalAction.Stay a -> PersonalService.stay(player, a.guard());
            case PersonalAction.GuardCamp a -> PersonalService.guardCamp(player, a.guard(), a.post());
            case PersonalAction.MoveIn a -> {
                BoardAccess access = BoardAccess.resolve(player, a.board(), false);
                yield access.refusal() != null ? new PersonalService.Done(new GuardOrders.Result(access.refusal()), null)
                        : PersonalService.moveIn(player, a.guard(), access.level(), a.board(), access.settlement());
            }
            case PersonalAction.MoveOut a -> PersonalService.moveOut(player, a.guard());
            case PersonalAction.Dismiss a -> PersonalService.dismiss(player, a.guard());
            case PersonalAction.Rename a -> PersonalService.rename(player, a.guard(), a.name());
            case PersonalAction.RecallAll a -> PersonalService.recallAll(player);
            case PersonalAction.Unassign a -> PersonalService.unassign(player, a.guard());
        };
        if (done.success()) send(player, true, done.message());
        else send(player, done.result());
        if (done.success()) {
            OrdersSync.refreshAll(player.level().getServer());
            OrdersSync.pushViews(player.level().getServer(), null, -1, player);
            sendPersonalView(player);
        }
    }

    private static void sendPersonalView(ServerPlayer player) {
        GarrisonNetwork.send(player, new PersonalViewPayload(PersonalSnapshots.of(player)));
    }

    // ---- guard gestures ---------------------------------------------------------------------------------------

    /** Orders scroll right-click on a guard: assigns it to the orders scroll's active territory as an area guard. */
    public static void assignWithOrders(ServerPlayer player, Guard guard) {
        if (!admit(player)) return;
        if (player.distanceToSqr(guard) > NetLimits.GUARD_REACH * NetLimits.GUARD_REACH) {
            tell(player, new GuardOrders.Result(reason("too_far")));
            return;
        }
        net.minecraft.world.item.ItemStack held = TerritoryService.heldOrders(player);
        UUID active = held.get(io.github.linusx1402.garrison.registry.ModDataComponents.ACTIVE_TERRITORY.get());
        if (active == null && held.has(io.github.linusx1402.garrison.registry.ModDataComponents.ACTIVE_CAMP.get())) {
            // M4-S3: a scroll that draws the camp puts the guard on the camp area (camp rules, see CampService.assign).
            GuardOrders.Result result = CampService.assign(player, guard, Optional.empty());
            tell(player, result);
            if (result.success()) {
                player.sendSystemMessage(Component.translatable("message.guardvillagersgarrison.net.assigned"), true);
                OrdersSync.pushViews(player.level().getServer(), null, guard.getId(), player);
            }
            return;
        }
        if (active == null) {
            tell(player, new GuardOrders.Result(reason("no_active_territory")));
            return;
        }
        Optional<Settlement> settlement = Memberships.actingSettlement(GarrisonData.get(player.level().getServer()), guard);
        // Role: area, else patrol (a territory with routes but no area still works), else post; none = nothing to guard.
        GuardOrders.Result result = inSettlement(player, settlement, active).orElseGet(() -> {
            var territory = GarrisonData.get(player.level().getServer()).territory(active);
            var role = territory.map(io.github.linusx1402.garrison.model.Coverage::scrollRole).orElse(io.github.linusx1402.garrison.model.GuardRole.AREA);
            if (role == null) return GuardOrders.Result.refuse("nothing_guard");
            Optional<UUID> post = role == io.github.linusx1402.garrison.model.GuardRole.POST
                    ? territory.map(t -> firstFreePost(player, t, guard)) : Optional.empty();
            return GuardOrders.assign(player, guard, active, role, post);
        });
        tell(player, result);
        if (result.success()) {
            player.sendSystemMessage(Component.translatable("message.guardvillagersgarrison.net.assigned"), true);
            OrdersSync.pushViews(player.level().getServer(), settlement.map(Settlement::id).orElse(null), guard.getId(), player);
        }
    }

    /** The first post no other guard holds; the first post when all are taken, so the order is refused with its holder. */
    private static UUID firstFreePost(ServerPlayer player, Territory territory, Guard guard) {
        for (Post p : territory.posts()) {
            if (PostHolders.ofTerritory(player.level().getServer(), territory, p.id(), guard.getUUID()).isEmpty()) return p.id();
        }
        return territory.posts().getFirst().id();
    }

    /** Sneak + right-click: opens the orders view when the player may give at least one order or is offered to recruit the guard. */
    public static void openOrders(ServerPlayer player, Guard guard) {
        if (!admit(player)) return;
        if (player.distanceToSqr(guard) > NetLimits.GUARD_REACH * NetLimits.GUARD_REACH) {
            tell(player, new GuardOrders.Result(reason("too_far")));
            return;
        }
        if (!mayView(player, guard)) {
            tell(player, new GuardOrders.Result(reason("no_orders")));
            return;
        }
        GarrisonNetwork.send(player, new GuardOrdersViewPayload(SnapshotFactory.orders(player, guard), true));
        OrdersSync.trackGuard(player, guard);
    }

    /** Refusals as a short action-bar message; success says nothing. */
    private static void tell(ServerPlayer player, GuardOrders.Result result) {
        if (result.refusal() != null) GarrisonNetwork.actionBar(player, result.refusal());
    }

    // ---- shared ---------------------------------------------------------------------------------------------

    /** Live, non-spectator player within the rate limit. Dead or spectating senders are ignored without an answer. */
    public static boolean admit(ServerPlayer player) {
        if (!Authority.isActing(player)) return false;
        if (LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) return true;
        send(player, false, reason("rate_limited"));
        return false;
    }

    private static void send(ServerPlayer player, GuardOrders.Result result) {
        send(player, result.success(), result.success() ? Component.empty() : result.refusal());
    }

    static void send(ServerPlayer player, boolean success, @Nullable Component message) {
        GarrisonNetwork.send(player, new ActionResultPayload(success, message == null ? Component.empty() : message));
    }
}
