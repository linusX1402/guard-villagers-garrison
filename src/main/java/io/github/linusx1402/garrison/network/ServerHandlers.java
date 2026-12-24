package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.block.BoardResolution;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Moving;
import io.github.linusx1402.garrison.command.Recruiting;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.command.TrustService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.reputation.ReputationService;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.Optional;
import java.util.UUID;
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
        if (payload.boardPos().isPresent()) {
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
        };
        if (result.success() && payload.action() instanceof GuardAction.Recruit) {
            send(player, true, reason("recruited", paid));
        } else {
            send(player, result);
        }
        if (result.success()) {
            OrdersSync.pushViews(player.level().getServer(), settlement.map(Settlement::id).orElse(null), guard.getId(), player);
            // A recruited guard left its settlement: every open board of it drops the member, and its scroll views follow.
            if (payload.action() instanceof GuardAction.Recruit) OrdersSync.refreshAll(player.level().getServer());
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
        };
        send(player, result);
        if (result.success()) OrdersSync.refreshAll(player.level().getServer());
        if (result.success()) {
            OrdersSync.pushViews(player.level().getServer(),
                    GarrisonData.get(player.level().getServer()).territory(id).map(Territory::settlementId).orElse(null), -1, player);
        }
    }

    /** Scroll click on a route point with a guard selected: the guard must be near the player and a member of the territory's settlement. */
    private static GuardOrders.Result assignRoute(ServerPlayer player, UUID territoryId, UUID guardId, UUID routeId) {
        if (!(player.level().getEntity(guardId) instanceof Guard guard) || !guard.isAlive() || guard.isRemoved()) {
            return new GuardOrders.Result(reason("unknown_guard"));
        }
        // ORDERS_REACH, not the 8-block guard reach: the player selects a guard, then clicks a far route point.
        if (player.distanceToSqr(guard) > NetLimits.ORDERS_REACH * NetLimits.ORDERS_REACH) {
            return new GuardOrders.Result(reason("too_far"));
        }
        GarrisonData data = GarrisonData.get(player.level().getServer());
        Optional<Settlement> settlement = Memberships.actingSettlement(data, guard);
        GuardOrders.Result result = inSettlement(player, settlement, territoryId)
                .orElseGet(() -> GuardOrders.assignRoute(player, guard, territoryId, routeId));
        if (result.success()) {
            String name = data.territory(territoryId).flatMap(t -> t.route(routeId)).map(r -> r.name()).orElse("");
            player.sendSystemMessage(Component.translatable("message.guardvillagersgarrison.net.route_assigned", name), true);
        }
        return result;
    }

    // ---- guard gestures ---------------------------------------------------------------------------------------

    /** Orders scroll right-click on a guard: assigns it to the orders scroll's active territory as an area guard. */
    public static void assignWithOrders(ServerPlayer player, Guard guard) {
        if (!admit(player)) return;
        if (player.distanceToSqr(guard) > NetLimits.GUARD_REACH * NetLimits.GUARD_REACH) {
            tell(player, new GuardOrders.Result(reason("too_far")));
            return;
        }
        UUID active = TerritoryService.heldOrders(player).get(io.github.linusx1402.garrison.registry.ModDataComponents.ACTIVE_TERRITORY.get());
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
                    ? territory.map(t -> t.posts().get(0).id()) : Optional.empty();
            return GuardOrders.assign(player, guard, active, role, post);
        });
        tell(player, result);
        if (result.success()) {
            player.sendSystemMessage(Component.translatable("message.guardvillagersgarrison.net.assigned"), true);
            OrdersSync.pushViews(player.level().getServer(), settlement.map(Settlement::id).orElse(null), guard.getId(), player);
        }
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
