package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.command.SettlementService;
import io.github.linusx1402.garrison.rules.SettlementRule;
import io.github.linusx1402.garrison.block.BoardResolution;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.CampService;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Moving;
import io.github.linusx1402.garrison.command.OwnershipService;
import io.github.linusx1402.garrison.command.PersonalService;
import io.github.linusx1402.garrison.command.Recruiting;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.command.TrustService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.ai.MountedDutyCheck;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.RideCheck;
import io.github.linusx1402.garrison.rules.Rideable;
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
    /** "Check for riders" can cost real tick time: a burst of 4, then about one per second, on top of {@link #LIMITER}. */
    private static final RateLimiter CHECK_LIMITER = new RateLimiter(4, 0.05);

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
        CHECK_LIMITER.forget(player);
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
        bindClaimedDesk(access.level(), pos, access.settlement());
        showBoard(player, access.level(), pos, access.settlement());
    }

    /** A desk that resolved through claimed land is saved as bound, so releasing its chunk is refused. Player-driven only. */
    private static void bindClaimedDesk(ServerLevel level, BlockPos pos, Settlement settlement) {
        GarrisonData data = GarrisonData.get(level.getServer());
        if (data.binding(level.dimension(), pos).isPresent()) return;
        if (data.settlementAt(level.dimension(), pos).filter(s -> s.id().equals(settlement.id())).isEmpty()) return;
        data.bind(level.dimension(), pos, settlement.id());
    }

    private static void showBoard(ServerPlayer player, ServerLevel level, BlockPos pos, Settlement settlement) {
        io.github.linusx1402.garrison.settlement.SettlementNaming.refresh(level.getServer(), settlement);
        GarrisonNetwork.send(player, new BoardViewPayload(pos, SnapshotFactory.board(player, level, settlement, pos), true));
        OrdersSync.trackBoard(player, pos, settlement.id());
    }

    /**
     * The question for the board at {@code pos}: join the settlement whose padding it stands in ({@link BoardResolution.Padding},
     * the candidate is set and only joining is offered), or found one ({@link BoardResolution.Unbound}, no candidate).
     * Nothing is saved: the question is derived.
     */
    public static void sendPrompt(ServerPlayer player, BlockPos pos, BoardResolution question) {
        var server = player.level().getServer();
        GarrisonData data = GarrisonData.get(server);
        Settlement candidate = question instanceof BoardResolution.Padding p ? p.settlement() : null;
        String name = candidate == null ? "" : data.name(candidate.id());
        GarrisonNetwork.send(player, new BoardPromptPayload(pos.immutable(), Optional.ofNullable(candidate).map(Settlement::id), name,
                SettlementService.foundState(server, player.getUUID()), GarrisonConfig.OWNED_SETTLEMENT_LIMIT.get()));
    }

    /**
     * The answer to the board prompt. The question is resolved again here, never taken from what the client was shown:
     * a board in claimed land is already bound, a board in a padding ring may only join (an answer that founds is refused),
     * a board on free land may only found. Found: rank, limit, name and free land are checked and the sender becomes the
     * owner. Join: refused when the settlement blacklists the sender. The candidate must still be the same; an already
     * bound board is left alone.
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
        GarrisonData data = GarrisonData.get(level.getServer());
        Settlement settlement;
        switch (GarrisonBoardBlock.resolve(level, pos, true)) {
            case BoardResolution.Bound b -> {
                if (SettlementRule.blacklisted(data.access(b.settlement().id()), player.getUUID())) send(player, false, reason("blacklisted"));
                // Answered meanwhile, or the land is claimed: nothing to found or join.
                return;
            }
            case BoardResolution.Padding p -> {
                if (!payload.candidate().equals(Optional.of(p.settlement().id()))) {
                    send(player, false, reason("prompt_stale"));
                    sendPrompt(player, pos, p);
                    return;
                }
                if (!payload.join()) {
                    send(player, false, reason("found_in_padding", data.name(p.settlement().id())));
                    sendPrompt(player, pos, p);
                    return;
                }
                if (SettlementRule.blacklisted(data.access(p.settlement().id()), player.getUUID())) {
                    send(player, false, reason("join_blacklisted"));
                    return;
                }
                data.bind(level.dimension(), pos, p.settlement().id());
                settlement = p.settlement();
            }
            case BoardResolution.Unbound u -> {
                if (payload.join() || payload.candidate().isPresent()) {
                    // The client still shows a settlement (or joining) that is not there any more.
                    send(player, false, reason("prompt_stale"));
                    sendPrompt(player, pos, u);
                    return;
                }
                SettlementService.Founded founded = SettlementService.found(player, level, pos, payload.name());
                if (founded.settlement() == null) {
                    send(player, founded.result());
                    return;
                }
                settlement = founded.settlement();
            }
        }
        showBoard(player, level, pos, settlement);
    }

    public static void onBoardAction(Player sender, BoardActionPayload payload) {
        if (!(sender instanceof ServerPlayer player) || !admit(player)) return;
        // Refresh only reads; every other board action is player-driven and may found (DECISIONS.md, Settlements).
        // A stale dissolve must never found a new settlement on an unbound board, so it reads only.
        boolean mayFound = !(payload.action() instanceof BoardAction.Refresh || payload.action() instanceof BoardAction.DissolveSettlement
                || payload.action() instanceof BoardAction.ApplyLand || payload.action() instanceof BoardAction.UpgradeLevel);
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
        // The land line (applied, upgraded) of a successful land action.
        Component[] landDone = {null};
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
            case BoardAction.UnassignOffline a -> unassignOffline(player, settlement, a.guard());
            case BoardAction.Claim a -> OwnershipService.claim(player, settlement);
            case BoardAction.Abandon a -> OwnershipService.abandon(player, settlement);
            case BoardAction.Transfer a -> OwnershipService.transfer(player, settlement, a.player());
            case BoardAction.ListAdd a -> OwnershipService.addToList(player, settlement, a.name(), a.blacklist());
            case BoardAction.ListRemove a -> OwnershipService.removeFromList(player, settlement, a.player(), a.blacklist());
            case BoardAction.ApplyLand a -> landResult(io.github.linusx1402.garrison.command.LandService.apply(player, payload.boardPos(),
                    io.github.linusx1402.garrison.command.LandService.batch(a.claim(), a.release())), landDone);
            case BoardAction.UpgradeLevel a -> landResult(io.github.linusx1402.garrison.command.LandService.upgrade(player, payload.boardPos()), landDone);
            case BoardAction.Refresh a -> GuardOrders.Result.OK;
        };
        if (!refresh) {
            if (result.success() && payload.action() instanceof BoardAction.MoveIn) send(player, true, reason("moved_in"));
            else if (result.success() && payload.action() instanceof BoardAction.MoveOut) send(player, true, reason("moved_out"));
            else if (result.success() && dissolved[0] != null) send(player, true, dissolved[0]);
            else if (result.success() && landDone[0] != null) send(player, true, landDone[0]);
            else send(player, result);
        }
        if (result.success() && payload.action() instanceof BoardAction.DissolveSettlement) return; // the settlement is gone: its views were closed
        if (result.success() && !refresh) OrdersSync.refreshAll(level.getServer());
        GarrisonNetwork.send(player, new BoardViewPayload(payload.boardPos(), SnapshotFactory.board(player, level, settlement, payload.boardPos()), false));
        OrdersSync.trackBoard(player, payload.boardPos(), settlement.id());
        if (result.success() && !refresh) OrdersSync.pushViews(level.getServer(), settlement.id(), -1, player);
    }

    private static GuardOrders.Result landResult(io.github.linusx1402.garrison.command.LandService.LandResult r, Component[] done) {
        if (!r.ok()) return new GuardOrders.Result(r.component());
        done[0] = r.component();
        return GuardOrders.Result.OK;
    }

    /** A member of the board's settlement that is not loaded; the same rights as unassigning a loaded one there. */
    private static GuardOrders.Result unassignOffline(ServerPlayer player, Settlement settlement, UUID guard) {
        boolean member = GarrisonData.get(player.level().getServer()).rosterEntry(guard)
                .filter(e -> e.settlement().filter(settlement.id()::equals).isPresent()).isPresent();
        if (!member) return new GuardOrders.Result(reason("not_listed"));
        return io.github.linusx1402.garrison.command.OfflineUnassign.apply(player, guard);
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
        // A home move names its guard by UUID: the guard need not be in the client's tracking range, only loaded here.
        Entity entity = payload.action() instanceof GuardAction.MoveHome move ? moveHomeGuard(player, move.guard())
                : player.level().getEntity(payload.entityId());
        if (!(entity instanceof Guard guard) || !guard.isAlive() || guard.isRemoved()) {
            send(player, false, reason("unknown_guard"));
            return;
        }
        Optional<Settlement> settlement;
        BoardAccess board = null;
        if (payload.action() instanceof GuardAction.MoveHome || payload.action() instanceof GuardAction.MountHorse) {
            boolean placement = payload.action() instanceof GuardAction.MoveHome;
            GuardOrders.Result scroll = placement ? scrollPlacement(player) : scrollOrder(player, guard);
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

        // The screen may show the rider next to the target (a pair on one camel): remember it, its view changes too.
        Guard partner = io.github.linusx1402.garrison.ai.Seats.partner(guard).orElse(null);
        boolean viewsPartner = partner != null && OrdersSync.viewedGuard(player) == partner;
        int paid = 0;
        GuardOrders.Result result = switch (payload.action()) {
            case GuardAction.Follow a -> GuardOrders.follow(player, guard);
            case GuardAction.StopFollowing a -> GuardOrders.stopFollowing(player, guard);
            case GuardAction.Stay a -> GuardOrders.stay(player, guard);
            case GuardAction.CancelStay a -> GuardOrders.cancelStay(player, guard);
            case GuardAction.SetHome a -> GuardOrders.setHome(player, guard);
            case GuardAction.Assign a -> inSettlement(player, settlement, a.territory())
                    .orElseGet(() -> GuardOrders.assign(player, guard, a.territory(), a.role(), a.post(), a.route()));
            case GuardAction.Rename a -> GuardOrders.rename(player, guard, a.name(), a.gender());
            case GuardAction.Release a -> GuardOrders.release(player, guard);
            case GuardAction.Recruit a -> {
                Recruiting.Outcome outcome = Recruiting.recruit(player, guard);
                paid = outcome.paid();
                yield outcome.result();
            }
            case GuardAction.MoveOut a -> settlement.isPresent() && guard.level() instanceof ServerLevel level
                    ? Moving.moveOut(player, guard, level, settlement.get())
                    : GuardOrders.Result.refuse("move_not_member");
            case GuardAction.Unassign a -> GuardOrders.unassign(player, guard);
            case GuardAction.MoveHome a -> GuardOrders.moveHome(player, guard, a.pos());
            case GuardAction.RoamSettlement a -> GuardOrders.roamSettlement(player, guard);
            case GuardAction.Mount a -> GuardOrders.mount(player, guard);
            case GuardAction.Dismount a -> GuardOrders.dismount(player, guard);
            case GuardAction.MountHorse a -> GuardOrders.mountHorse(player, guard, a.horse());
            case GuardAction.SwapSeats a -> GuardOrders.swapSeats(player, guard);
            case GuardAction.DismountBoth a -> io.github.linusx1402.garrison.command.PairDismount.dismountBoth(player, guard);
        };
        if (result.success() && payload.action() instanceof GuardAction.Recruit) {
            send(player, true, reason("recruited", paid));
        } else {
            UUID[] ride = rideIds(guard, payload.action());
            sendRide(player, result, ride[0], ride[1]);
            if (result.success() && payload.action() instanceof GuardAction.Assign && Mounts.ridesOwnMount(guard)) clearRide(player, ride[0], ride[1]);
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
            GarrisonNetwork.send(player, new GuardOrdersViewPayload(SnapshotFactory.orders(player, guard)));
            OrdersSync.trackGuard(player, guard);
            // A screen open at the partner is answered with the partner's view, which the client keeps; the target's view alone would be dropped.
            if (result.success() && viewsPartner && partner.isAlive() && mayView(player, partner)) {
                GarrisonNetwork.send(player, new GuardOrdersViewPayload(SnapshotFactory.orders(player, partner)));
                OrdersSync.trackGuard(player, partner);
            }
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
        UUID shapeOf = switch (payload.action()) {
            case OrdersAction.AssignRoute a -> a.route();
            case OrdersAction.AssignPost a -> a.post();
            default -> RideBlockersPayload.WHOLE;
        };
        sendRide(player, result, id, shapeOf);
        if (result.success() && (payload.action() instanceof OrdersAction.AssignRoute || payload.action() instanceof OrdersAction.AssignPost
                || payload.action() instanceof OrdersAction.AssignArea)) {
            clearRide(player, id, shapeOf);
        }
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

    /**
     * What a placement order (move the home, assign to an area, post or route) needs: a scroll in a hand. The guard may
     * be any distance away; it only has to be loaded in the player's level. The spot itself stays within
     * {@link NetLimits#ORDERS_REACH} of the player (checked with the spot).
     */
    private static GuardOrders.Result scrollPlacement(ServerPlayer player) {
        if (!TerritoryService.holdsOrders(player)) return new GuardOrders.Result(reason("no_scroll"));
        return GuardOrders.Result.OK;
    }

    /** The guard of a home move by UUID; null (so "unknown guard") when it is not loaded here or the player may give it no order at all. */
    private static @Nullable Entity moveHomeGuard(ServerPlayer player, UUID id) {
        Entity entity = player.level().getEntity(id);
        return entity instanceof Guard guard && io.github.linusx1402.garrison.command.Authority.allowed(player, guard) != 0 ? entity : null;
    }

    /** Gives a placement order to the guard with this UUID in the player's level, once {@link #scrollPlacement} allows it: no distance limit. */
    private static GuardOrders.Result toScrollGuard(ServerPlayer player, UUID guardId, Function<Guard, GuardOrders.Result> order) {
        if (!(moveHomeGuard(player, guardId) instanceof Guard guard) || !guard.isAlive() || guard.isRemoved()) {
            return new GuardOrders.Result(reason("unknown_guard"));
        }
        GuardOrders.Result scroll = scrollPlacement(player);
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
            case CampAction.StartRoute a -> CampService.startRoute(player, a.pos());
            case CampAction.InsertRoutePoint a -> CampService.insertRoutePoint(player, a.after(), a.at(), a.pos());
            case CampAction.RemoveRoutePoint a -> CampService.removeRoutePoint(player, a.index(), a.at());
            case CampAction.FinishRoute a -> CampService.finishRoute(player, a.index(), a.at());
            case CampAction.RemoveRoute a -> CampService.removeRoute(player);
            case CampAction.AssignRoute a -> assignCampRoute(player, a.guard());
            case CampAction.AssignGuard a -> toScrollGuard(player, a.guard(), g -> CampService.assignOwn(player, g, a.post()));
        };
        UUID campShape = action instanceof CampAction.AssignGuard a ? a.post().orElse(RideBlockersPayload.WHOLE) : RideBlockersPayload.WHOLE;
        if (!result.success()) {
            sendRide(player, result, player.getUUID(), campShape);
            return;
        }
        if (action instanceof CampAction.AssignGuard || action instanceof CampAction.AssignRoute) clearRide(player, player.getUUID(), campShape);
        String done = switch (action) {
            case CampAction.SetUp a -> "set_up";
            case CampAction.Break a -> "broken";
            case CampAction.SetArea a -> "area_set";
            case CampAction.AddPost a -> "post_added";
            case CampAction.RemovePost a -> "post_removed";
            case CampAction.Select a -> a.on() ? "selected" : "deselected";
            case CampAction.RenamePost a -> "post_renamed";
            case CampAction.StartRoute a -> "route_started";
            case CampAction.InsertRoutePoint a -> "route_point_added";
            case CampAction.RemoveRoutePoint a -> "route_point_removed";
            case CampAction.FinishRoute a -> "route_finished";
            case CampAction.RemoveRoute a -> "route_removed";
            case CampAction.AssignRoute a -> "route_assigned";
            case CampAction.AssignGuard a -> a.post().isPresent() ? "guard_on_post" : "guard_on_camp";
        };
        send(player, true, Component.translatable("message.guardvillagersgarrison.camp." + done));
        if (action instanceof CampAction.AssignGuard a && player.level().getEntity(a.guard()) instanceof Guard guard) {
            OrdersSync.pushViews(player.level().getServer(), null, guard.getId(), player);
        }
        // Only the owner's scroll shows the camp; a break also clears its now stale selection.
        OrdersSync.sync(player);
    }

    /** Scroll click on a camp route point with a guard selected: the same scroll and range check as {@link CampAction.AssignGuard}. */
    private static GuardOrders.Result assignCampRoute(ServerPlayer player, UUID guardId) {
        GuardOrders.Result result = toScrollGuard(player, guardId, g -> CampService.assignOwnRoute(player, g));
        if (result.success() && player.level().getEntity(guardId) instanceof Guard guard) {
            OrdersSync.pushViews(player.level().getServer(), null, guard.getId(), player);
        }
        return result;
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
            case PersonalAction.CancelStay a -> PersonalService.cancelStay(player, a.guard());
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
            case PersonalAction.FollowAll a -> PersonalService.followAll(player, a.follow());
            case PersonalAction.Multi a -> {
                if (a.order() != PersonalAction.MultiOrder.MOVE_IN) yield PersonalService.multi(player, a.guards(), a.order());
                BoardAccess access = a.board().isPresent() ? BoardAccess.resolve(player, a.board().get(), false) : null;
                if (access == null) yield new PersonalService.Done(new GuardOrders.Result(net.minecraft.network.chat.Component.translatable("message.guardvillagersgarrison.net.no_board")), null);
                yield access.refusal() != null ? new PersonalService.Done(new GuardOrders.Result(access.refusal()), null)
                        : PersonalService.multiMoveIn(player, a.guards(), access.level(), a.board().get(), access.settlement());
            }
            case PersonalAction.Unassign a -> PersonalService.unassign(player, a.guard());
            case PersonalAction.AddTrusted a -> new PersonalService.Done(TrustService.add(player, a.name()), null);
            case PersonalAction.RemoveTrusted a -> new PersonalService.Done(TrustService.remove(player, a.player()), null);
        };
        if (done.success()) send(player, true, done.message());
        else send(player, done.result());
        UUID personalShape = action instanceof PersonalAction.GuardCamp g ? g.post().orElse(RideBlockersPayload.WHOLE) : RideBlockersPayload.WHOLE;
        sendBlockers(player, player.getUUID(), personalShape, done.blockers());
        if (done.success() && action instanceof PersonalAction.GuardCamp) clearRide(player, player.getUUID(), personalShape);
        if (done.success()) {
            OrdersSync.refreshAll(player.level().getServer());
            OrdersSync.pushViews(player.level().getServer(), null, -1, player);
            sendPersonalView(player);
        }
    }

    private static void sendPersonalView(ServerPlayer player) {
        GarrisonNetwork.send(player, new PersonalViewPayload(PersonalSnapshots.of(player)));
    }

    // ---- check for riders ----------------------------------------------------------------------------------------

    /**
     * "Check for riders" on a territory, a shape of it, or the sender's own camp. Order: rate limit, access exactly as strict as
     * viewing that territory (the board's settlement, or the settlement the held scroll shows; a camp: its owner with a scroll),
     * the shape exists in it, then the check on the zone's own level. Nothing the client sends is checked as a position, and an
     * unknown id answers like no access. The blockers go to the sender only; after "ok" an empty payload clears an old highlight.
     */
    public static void onRideCheckRequest(Player sender, RideCheckRequestPayload payload) {
        if (!(sender instanceof ServerPlayer player) || !admit(player)) return;
        if (!CHECK_LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) {
            send(player, false, reason("rate_limited"));
            return;
        }
        GarrisonData data = GarrisonData.get(player.level().getServer());
        ServerLevel level;
        Territory zone;
        UUID owner = payload.territory();
        if (owner.equals(player.getUUID())) {
            // The camp: its owner only, with the scroll that shows it, in the camp's own dimension.
            Optional<io.github.linusx1402.garrison.model.Camp> camp = data.camp(owner);
            if (payload.boardPos().isPresent() || !TerritoryService.holdsOrders(player) || camp.isEmpty()
                    || !camp.get().dimension().equals(player.level().dimension())) {
                send(player, false, reason("unknown_territory"));
                return;
            }
            level = (ServerLevel) player.level();
            zone = camp.get().view(owner);
        } else {
            Optional<Territory> territory = data.territory(owner);
            Optional<Settlement> settlement = territory.flatMap(t -> data.settlement(t.settlementId()));
            if (payload.boardPos().isPresent()) {
                BoardAccess access = BoardAccess.resolve(player, payload.boardPos().get(), false);
                if (access.refusal() != null) {
                    send(player, false, access.refusal());
                    return;
                }
                level = access.level();
                if (settlement.isEmpty() || !settlement.get().id().equals(access.settlement().id())) {
                    send(player, false, reason("unknown_territory"));
                    return;
                }
            } else {
                level = (ServerLevel) player.level();
                if (settlement.isEmpty() || !scrollShows(player, data, settlement.get())) {
                    send(player, false, reason("unknown_territory"));
                    return;
                }
            }
            if (!settlement.get().dimension().equals(level.dimension())) {
                send(player, false, reason("unknown_territory"));
                return;
            }
            zone = territory.get();
        }
        GuardRole role;
        Optional<UUID> post = Optional.empty();
        Optional<UUID> route = Optional.empty();
        UUID shape = payload.shape().orElse(RideBlockersPayload.WHOLE);
        if (payload.shape().isEmpty()) {
            role = GuardRole.AREA;
        } else if (zone.areas().stream().anyMatch(a -> a.id().equals(shape))) {
            role = GuardRole.AREA;
            // One area is judged alone, under its own cache key.
            zone = zone.withAreas(zone.areas().stream().filter(a -> a.id().equals(shape)).toList());
        } else if (zone.route(shape).filter(r -> r.points().size() >= 2).isPresent()) {
            role = GuardRole.PATROL;
            route = Optional.of(shape);
        } else if (zone.posts().stream().anyMatch(p -> p.id().equals(shape))) {
            role = GuardRole.POST;
            post = Optional.of(shape);
        } else {
            send(player, false, reason("unknown_territory"));
            return;
        }
        MountedDutyCheck.Result result = MountedDutyCheck.check(level, owner, zone, role, post, route, null, io.github.linusx1402.garrison.rules.MountKind.HORSE);
        if (result.ok()) {
            boolean horsesOnly = io.github.linusx1402.garrison.ai.MountedDutyCheck.horsesOnly(level, owner, zone, role, post, route, result);
            send(player, true, reason(horsesOnly ? "ride_check_horses_only" : "ride_check_ok"));
            GarrisonNetwork.send(player, new RideBlockersPayload(owner, shape, List.of()));
            return;
        }
        var first = result.first().get();
        if (result.unloaded()) {
            send(player, GuardOrders.Result.refuseRide("ride_check_unloaded", result.blockers()));
            return;
        }
        BlockPos at = first.pos();
        GuardOrders.Result refusal = GuardOrders.Result.refuseRide("duty_not_rideable", result.blockers(),
                Component.translatable("message.guardvillagersgarrison.ride_blocker." + first.reason().key()),
                at.getX() + ", " + at.getY() + ", " + at.getZ());
        sendRide(player, refusal, owner, shape);
    }

    /** Whether the held scroll shows this settlement: a ranked holder, with it the active territory's or the one the player stands in. */
    public static boolean scrollShows(ServerPlayer player, GarrisonData data, Settlement settlement) {
        net.minecraft.world.item.ItemStack stack = TerritoryService.heldOrders(player);
        if (stack.isEmpty() || !Authority.manages(player, settlement.id())) return false;
        // As SnapshotFactory.orders: no territories while the scroll has the camp selected.
        if (stack.has(io.github.linusx1402.garrison.registry.ModDataComponents.ACTIVE_CAMP.get())) return false;
        UUID activeId = stack.get(io.github.linusx1402.garrison.registry.ModDataComponents.ACTIVE_TERRITORY.get());
        Optional<Settlement> shown = activeId == null
                ? (player.level() instanceof ServerLevel sl ? SnapshotFactory.displayedAt(data, sl, player.blockPosition()) : Optional.<Settlement>empty())
                : data.territory(activeId).flatMap(t -> data.settlement(t.settlementId()))
                        .filter(s -> s.dimension().equals(player.level().dimension()));
        return shown.isPresent() && shown.get().id().equals(settlement.id());
    }

    // ---- shared ---------------------------------------------------------------------------------------------

    /** Live, non-spectator player within the rate limit. Dead or spectating senders are ignored without an answer. */
    public static boolean admit(ServerPlayer player) {
        if (!Authority.isActing(player)) return false;
        if (LIMITER.tryAcquire(player.getUUID(), player.level().getGameTime())) return true;
        send(player, false, reason("rate_limited"));
        return false;
    }

    /** The answer to an order, and when a mounted duty check refused it, the cells that block (only to the ordering player). */
    private static void sendRide(ServerPlayer player, GuardOrders.Result result, UUID territory, UUID shape) {
        send(player, result);
        if (!result.success()) sendBlockers(player, territory, shape, result.blockers());
    }

    /** An accepted order: an empty payload clears an old highlight of that shape. */
    private static void clearRide(ServerPlayer player, UUID territory, UUID shape) {
        GarrisonNetwork.send(player, new RideBlockersPayload(territory, shape, List.of()));
    }

    /**
     * Blockers to highlight, only to {@code player}. Unloaded ones are no use to highlight, so a refusal with only those sends
     * the message alone.
     */
    private static void sendBlockers(ServerPlayer player, UUID territory, UUID shape, List<RideCheck.Blocker> blockers) {
        List<RideCheck.Blocker> cells = blockers.stream().filter(b -> b.reason() != Rideable.Reason.UNLOADED).toList();
        if (cells.isEmpty()) return;
        GarrisonNetwork.send(player, RideBlockersPayload.of(territory, shape, cells));
    }

    /** Territory (or camp owner) and shape a guard order was about: the assigned shape, else the guard's current duty. */
    private static UUID[] rideIds(Guard guard, GuardAction action) {
        if (action instanceof GuardAction.Assign a) {
            return new UUID[] {a.territory(), a.post().or(a::route).orElse(RideBlockersPayload.WHOLE)};
        }
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        UUID territory = duty.role().isCamp() ? duty.owner().orElse(RideBlockersPayload.WHOLE)
                : duty.territoryId().orElse(RideBlockersPayload.WHOLE);
        return new UUID[] {territory, duty.postId().or(duty::routeId).orElse(RideBlockersPayload.WHOLE)};
    }

    private static void send(ServerPlayer player, GuardOrders.Result result) {
        send(player, result.success(), result.success() ? Component.empty() : result.refusal());
    }

    static void send(ServerPlayer player, boolean success, @Nullable Component message) {
        GarrisonNetwork.send(player, new ActionResultPayload(success, message == null ? Component.empty() : message));
    }
}
