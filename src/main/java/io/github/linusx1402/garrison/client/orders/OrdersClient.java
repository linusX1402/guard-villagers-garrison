package io.github.linusx1402.garrison.client.orders;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Names;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.OrdersAction;
import io.github.linusx1402.garrison.network.OrdersActionPayload;
import io.github.linusx1402.garrison.network.OrdersFrame;
import io.github.linusx1402.garrison.network.OrdersTerritoryPayload;
import io.github.linusx1402.garrison.network.ClientCache;
import io.github.linusx1402.garrison.network.ClientListener;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModItems;
import io.github.linusx1402.garrison.rules.Footing;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Client side of the orders scroll: reads what the server synced, turns clicks into {@link OrdersActionPayload}s and decides
 * what the preview and the action bar show. One instance of state, used from the client main thread only.
 */
public final class OrdersClient implements ClientListener {
    public static final OrdersClient INSTANCE = new OrdersClient();

    public static final KeyMapping.Category CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "orders"));
    public static final KeyMapping HEIGHT_KEY =
            new KeyMapping("key." + GarrisonMod.MOD_ID + ".orders_height", InputConstants.KEY_LALT, CATEGORY);
    public static final KeyMapping RENAME_KEY =
            new KeyMapping("key." + GarrisonMod.MOD_ID + ".orders_rename", InputConstants.KEY_R, CATEGORY);

    /** How far along the crosshair a block can be picked. The server accepts shapes up to this far from the player. */
    private static final double PICK_RANGE = 64;
    private static final int STATUS_REFRESH_TICKS = 40;
    private static final int FLASH_TICKS = 60;
    private static final int AWAIT_TICKS = 100;

    public final SelectionState state = new SelectionState();
    private long tick;
    private @Nullable Component lastStatus;
    private long lastStatusTick;
    private @Nullable Component flash;
    private long flashUntil;
    private long awaitingUntil;
    private boolean awaitingArea;
    /** One entry per click sent and not yet answered, oldest first; the consumer runs when the server says it worked. */
    private final java.util.ArrayDeque<java.util.function.Consumer<ActionResultPayload>> answers = new java.util.ArrayDeque<>();
    private @Nullable Area tickArea;
    /** First point of a route we started and are waiting to see in the synced territory. */
    private @Nullable BlockPos startAt;
    private long startUntil;
    /** A selection set from an answer may predate the territory sync that contains it. */
    private long selectionGraceUntil;

    private OrdersClient() {}

    /** A guard was right-clicked with the scroll and has not been sent anywhere yet. */
    boolean guardPending() {
        return state.guard(tick) != null;
    }

    // ---- what the player holds ----------------------------------------------------------------------------

    /** An orders scroll in a hand, with the territory it draws into when that is known and drawable. */
    public record Held(InteractionHand hand, ItemStack stack, @Nullable Territory active, java.util.List<Territory> all) {
        public boolean ready() {
            return active != null;
        }
    }

    /** The orders scroll in the main hand, else the off hand; null when neither holds one. Missing active territory = not ready. */
    public @Nullable Held held() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return null;
        InteractionHand hand;
        if (player.getMainHandItem().is(ModItems.ORDERS_SCROLL.get())) hand = InteractionHand.MAIN_HAND;
        else if (player.getOffhandItem().is(ModItems.ORDERS_SCROLL.get())) hand = InteractionHand.OFF_HAND;
        else return null;
        ItemStack stack = player.getItemInHand(hand);
        UUID id = stack.get(ModDataComponents.ACTIVE_TERRITORY.get());
        OrdersTerritoryPayload sync = ClientCache.orders();
        Territory active = null;
        if (id != null) {
            // Deleted territories stay on the stack; the server's list is the truth, so a missing one is "none".
            for (Territory t : sync.territories()) {
                if (t.id().equals(id)) active = t;
            }
        }
        return new Held(hand, stack, active, sync.territories());
    }

    // ---- evaluation: one pass shared by the tick (action bar) and the render (preview) ----------------------

    /** The aimed-at block, the shape or point the mode would make there, and whether the client thinks it is fine. */
    public record Eval(Held held, @Nullable BlockHitResult hit, @Nullable Area area, @Nullable BlockPos spot,
                       @Nullable Removal removal, Optional<String> invalid, @Nullable Removal.OfPatrolPoint point) {}

    /** The selected route and point resolved against the synced territory. */
    public record SelectedPoint(PatrolRoute route, int index) {
        public BlockPos pos() {
            return route.points().get(index);
        }
    }

    /** The selection looked up in the territory; null when nothing is selected or the route or block is gone. */
    public @Nullable SelectedPoint selectedPoint(Territory territory) {
        UUID id = state.routeId();
        if (id == null) return null;
        for (PatrolRoute route : territory.routes()) {
            if (!route.id().equals(id)) continue;
            for (int i = 0; i < route.points().size(); i++) {
                BlockPos p = route.points().get(i);
                if (p.getX() == state.pointX() && p.getY() == state.pointY() && p.getZ() == state.pointZ()) return new SelectedPoint(route, i);
            }
        }
        return null;
    }

    public @Nullable BlockHitResult pick(float partial) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return null;
        return player.pick(PICK_RANGE, partial, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit : null;
    }

    public @Nullable Eval evaluate(float partial) {
        Held held = held();
        Minecraft mc = Minecraft.getInstance();
        if (held == null || !held.ready() || mc.player == null || mc.level == null) return null;
        BlockHitResult hit = pick(partial);
        BlockPos block = hit == null ? null : hit.getBlockPos();
        ClientLevel level = mc.level;
        BlockPos at = mc.player.blockPosition();
        Territory territory = held.active();
        Removal.OfPatrolPoint point = block == null ? null : Removal.findPoint(territory, block.getX(), block.getY(), block.getZ());
        Optional<OrdersFrame> frame = ClientCache.orders().frame();
        switch (state.mode()) {
            case RECTANGLE, CIRCLE -> {
                Area area = null;
                if (state.pending() && state.mode() == OrdersMode.CIRCLE) {
                    area = state.areaAt(state.anchorX(), state.anchorY(), state.anchorZ());
                } else if (block != null) {
                    area = state.areaAt(block.getX(), block.getY(), block.getZ());
                }
                Optional<String> invalid = area == null ? Optional.empty()
                        : ClientChecks.checkArea(area, territory.areas().size(), at.getX(), at.getY(), at.getZ(), level.getMinY(), level.getMaxY());
                if (invalid.isEmpty() && area != null && frame.isPresent()) {
                    invalid = ClientChecks.checkReach(area, frame.get().centre(), frame.get().shapeReach());
                }
                return new Eval(held, hit, area, null, null, invalid, point);
            }
            case POST, PATROL -> {
                if (block == null) return new Eval(held, hit, null, null, null, Optional.empty(), point);
                BlockPos spot = block.above();
                boolean post = state.mode() == OrdersMode.POST;
                SelectedPoint selected = post ? null : selectedPoint(territory);
                int count = post ? territory.posts().size() : selected != null ? selected.route().points().size() : territory.routes().size();
                int limit = post ? Limits.POSTS_PER_TERRITORY : selected != null ? Limits.PATROL_POINTS : Limits.ROUTES_PER_TERRITORY;
                Optional<String> invalid = ClientChecks.checkSpot(spot.getX(), spot.getY(), spot.getZ(), count, limit,
                        Math.sqrt(mc.player.distanceToSqr(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5)),
                        level.getMinY(), level.getMaxY());
                if (invalid.isEmpty() && frame.isPresent()) {
                    invalid = ClientChecks.checkReach(spot, selected == null ? null : selected.route(), frame.get().centre(), frame.get().shapeReach());
                }
                if (invalid.isEmpty()) invalid = standingRoom(level, spot);
                if (invalid.isEmpty() && post && territory.posts().stream().anyMatch(p -> p.pos().equals(spot))) {
                    invalid = Optional.of("duplicate_spot");
                }
                if (invalid.isEmpty() && selected != null && point == null && selected.route().points().contains(spot)) {
                    invalid = Optional.of("duplicate_spot");
                }
                if (invalid.isEmpty() && selected != null) {
                    var points = selected.route().points();
                    BlockPos next = selected.index() + 1 < points.size() ? points.get(selected.index() + 1) : null;
                    invalid = ClientChecks.checkSpacing(spot, selected.pos(), next,
                            spacing());
                    if (invalid.isEmpty() && selected.index() == points.size() - 1 && point == null) {
                        invalid = ClientChecks.checkClosing(selected.route().insertAfter(selected.index(), spot).points(),
                                selected.route().join(), spacing());
                    }
                }
                return new Eval(held, hit, null, spot, null, invalid, point);
            }
            case REMOVE -> {
                Removal removal = block == null ? null : Removal.find(territory, block.getX(), block.getY(), block.getZ());
                if (mc.player.isShiftKeyDown() && removal instanceof Removal.OfPatrolPoint p) removal = new Removal.OfRoute(p.route());
                return new Eval(held, hit, null, null, removal, Optional.empty(), point);
            }
        }
        return null;
    }

    /** The number a refusal text names: the shape reach for the two reach refusals, else the patrol spacing (others ignore it). */
    private static int argument(String key) {
        if (key.equals("shape_far_centre") || key.equals("route_beyond_reach")) {
            return ClientCache.orders().frame().map(OrdersFrame::shapeReach).orElse(0);
        }
        return spacing();
    }

    /** The patrol spacing limit as the refusal text's argument (other refusals ignore it). */
    private static int spacing() {
        return io.github.linusx1402.garrison.config.LiveConfig.get(io.github.linusx1402.garrison.GarrisonConfig.MAX_PATROL_SPACING);
    }

    private static Optional<String> standingRoom(ClientLevel level, BlockPos spot) {
        return Footing.check(level, spot);
    }

    // ---- per tick ------------------------------------------------------------------------------------------

    public void onClientTick() {
        tick++;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            state.updateContext(null);
            return;
        }
        Held held = held();
        SelectionState.Context context = held != null && held.ready()
                ? new SelectionState.Context(held.active().id(), mc.level.dimension().identifier().toString(),
                        player.getInventory().getSelectedSlot(), held.hand() == InteractionHand.OFF_HAND)
                : null;
        state.updateContext(context);
        if (tick > awaitingUntil) {
            awaitingArea = false;
            answers.clear();
        }
        if (held == null || !held.ready()) {
            startAt = null;
        } else {
            followRoutes(held.active());
        }

        if (held == null) {
            tickArea = null;
            lastStatus = null;
            return;
        }
        Eval eval = held.ready() ? evaluate(1.0F) : null;
        tickArea = eval == null ? null : eval.area();
        Component text = flash != null && tick < flashUntil ? flash : status(held, eval);
        if (!text.equals(lastStatus) || tick - lastStatusTick >= STATUS_REFRESH_TICKS) {
            // Held back while a foreign overlay message is on the bar; then we simply try again next tick.
            if (io.github.linusx1402.garrison.client.WrappedOverlay.showStatus(text, !text.equals(lastStatus))) {
                lastStatus = text;
                lastStatusTick = tick;
            }
        }
    }

    /**
     * Keeps the route selection honest against the synced territory: a started route is selected once it shows up, and a
     * selection whose route or block is gone is dropped (unless a start or insert answer is still on its way).
     */
    private void followRoutes(Territory territory) {
        BlockPos start = startAt;
        if (start != null) {
            if (tick > startUntil) {
                startAt = null;
            } else {
                for (PatrolRoute route : territory.routes()) {
                    if (!route.points().isEmpty() && route.points().get(0).equals(start)) {
                        state.selectPoint(route.id(), start.getX(), start.getY(), start.getZ());
                        startAt = null;
                        break;
                    }
                }
            }
        }
        if (state.hasRouteSelection() && startAt == null && answers.isEmpty() && tick > selectionGraceUntil
                && selectedPoint(territory) == null) {
            state.clearRouteSelection();
        }
    }

    /** The shape the aimed-at click would make, as of the last tick; the scan cache scans it first. */
    @Nullable Area candidateArea() {
        return tickArea;
    }

    private Component status(Held held, @Nullable Eval eval) {
        if (!held.ready()) return Component.translatable("message.guardvillagersgarrison.orders.hint");
        Component mode = Component.translatable(state.mode().translationKey());
        if (state.guard(tick) != null) {
            return Component.translatable("message.guardvillagersgarrison.orders.status", mode,
                    Component.translatable("message.guardvillagersgarrison.orders.status.guard_pending"));
        }
        if (eval != null && eval.invalid().isPresent()) {
            return Component.translatable("message.guardvillagersgarrison.orders.invalid", mode,
                    Component.translatable("message.guardvillagersgarrison.territory." + eval.invalid().get(), argument(eval.invalid().get()))).withStyle(ChatFormatting.RED);
        }
        String base = "message.guardvillagersgarrison.orders.status.";
        Component instruction = switch (state.mode()) {
            case RECTANGLE -> {
                if (!state.pending()) yield Component.translatable(base + "rect_first");
                Area a = eval == null ? null : eval.area();
                yield a instanceof RectArea r ? Component.translatable(base + "rect_second", r.sizeX(), r.sizeZ())
                        : Component.translatable(base + "rect_second", "?", "?");
            }
            case CIRCLE -> state.pending() ? Component.translatable(base + "circle_second", state.radius())
                    : Component.translatable(base + "circle_first", state.radius());
            case POST -> Component.translatable(base + "post");
            case PATROL -> patrolText(held.active(), eval);
            case REMOVE -> removalText(held.active(), eval == null ? null : eval.removal());
        };
        if (state.mode().drawsArea()) {
            Area a = eval == null ? null : eval.area();
            if (a instanceof RectArea r) {
                return Component.translatable("message.guardvillagersgarrison.orders.status_height", mode, instruction,
                        r.minY(), r.maxY(), r.sizeY());
            }
            if (a instanceof CircleArea c) {
                return Component.translatable("message.guardvillagersgarrison.orders.status_height", mode, instruction,
                        c.minY(), c.maxY(), c.maxY() - c.minY() + 1);
            }
        }
        return Component.translatable("message.guardvillagersgarrison.orders.status", mode, instruction);
    }

    private static Component removalText(Territory territory, @Nullable Removal removal) {
        String base = "message.guardvillagersgarrison.orders.status.";
        return switch (removal) {
            case null -> Component.translatable(base + "remove_none");
            case Removal.OfPost p -> Component.translatable(base + "remove_post");
            case Removal.OfPatrolPoint p -> Component.translatable(base + "remove_patrol", p.index() + 1);
            case Removal.OfRoute r -> Component.translatable(base + "remove_route", routeName(territory, r.route()));
            case Removal.OfArea a -> Component.translatable(base + "remove_area");
        };
    }

    private Component patrolText(Territory territory, @Nullable Eval eval) {
        String base = "message.guardvillagersgarrison.orders.status.";
        if (eval != null && eval.point() != null) {
            Removal.OfPatrolPoint p = eval.point();
            return Component.translatable(base + "patrol_on_point", routeName(territory, p.route()), p.index() + 1);
        }
        SelectedPoint selected = selectedPoint(territory);
        if (selected != null) {
            return Component.translatable(base + "patrol_selected", routeName(territory, selected.route().id()), selected.index() + 1);
        }
        return Component.translatable(base + "patrol_new");
    }

    /** The route's display name ("Route n" when it has none). */
    static String routeName(Territory territory, UUID route) {
        for (int i = 0; i < territory.routes().size(); i++) {
            if (territory.routes().get(i).id().equals(route)) return DisplayNames.route(territory.routes().get(i).name(), i);
        }
        return "?";
    }

    // ---- input ---------------------------------------------------------------------------------------------

    /** What a scroll would mean right now, or null when the hotbar should keep it. */
    public @Nullable Runnable scrollAction(int wheel, boolean sneaking, boolean heightKey) {
        Held held = held();
        if (held == null || !held.ready()) return null;
        OrdersMode mode = state.mode();
        if (heightKey && mode.drawsArea()) return () -> state.adjustHeight(wheel > 0 ? 1 : -1, sneaking);
        if (sneaking) return () -> state.cycleMode(wheel > 0 ? -1 : 1);
        if (mode == OrdersMode.CIRCLE && state.pending()) return () -> state.adjustRadius(wheel > 0 ? 1 : -1);
        return null;
    }

    /**
     * A use-key click while a ready orders scroll is held. Returns true when it was ours (the caller cancels the vanilla
     * action). Entities are left alone: clicks on guards are S08's gestures.
     */
    public boolean onUse(float partial) {
        Minecraft mc = Minecraft.getInstance();
        Held held = held();
        if (mc.player == null || held == null || !held.ready()) return false;
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY) return false;
        BlockHitResult hit = pick(partial);
        boolean sneaking = mc.player.isShiftKeyDown();
        if (hit != null && !sneaking && !state.pending() && mc.level != null
                && mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof GarrisonBoardBlock) {
            return false;
        }
        Eval eval = evaluate(partial);
        if (eval == null) return true;
        Territory active = held.active();
        UUID territory = active.id();
        UUID guard = state.guard(tick);
        Removal.OfPatrolPoint point = eval.point();
        SelectedPoint selected = selectedPoint(active);
        boolean aimedSelected = point != null && state.isSelected(point.route(), point.pos().getX(), point.pos().getY(), point.pos().getZ());
        PatrolClicks.Kind kind = PatrolClicks.decide(state.mode(), sneaking, point != null, aimedSelected,
                state.hasRouteSelection(), guard != null, point == null && eval.spot() != null);
        if (kind == PatrolClicks.Kind.INSERT && selected == null) {
            // The selected point vanished since the last tick: start a route instead.
            state.clearRouteSelection();
            kind = PatrolClicks.Kind.START_ROUTE;
        }
        String lang = "message.guardvillagersgarrison.";
        switch (kind) {
            case CLEAR -> {
                state.clearAll();
                return true;
            }
            case ASSIGN -> {
                sent(false, result -> flash(result.message().copy().withStyle(ChatFormatting.GREEN)));
                ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.AssignRoute(guard, point.route())));
                state.forgetGuard();
                return true;
            }
            case SELECT -> {
                state.selectPoint(point.route(), point.pos().getX(), point.pos().getY(), point.pos().getZ());
                return true;
            }
            case DESELECT -> {
                state.clearRouteSelection();
                return true;
            }
            case FINISH -> {
                int size = 0;
                for (PatrolRoute r : active.routes()) if (r.id().equals(point.route())) size = r.points().size();
                if (size < 2) {
                    flash(Component.translatable(lang + "territory.patrol_too_short").withStyle(ChatFormatting.RED));
                    return true;
                }
                for (PatrolRoute r : active.routes()) {
                    if (!r.id().equals(point.route())) continue;
                    PatrolRoute finished = r.finish(point.index());
                    if (ClientChecks.checkClosing(finished.points(), finished.join(), spacing()).isPresent()) {
                        flash(Component.translatable(lang + "territory.patrol_spacing", spacing()).withStyle(ChatFormatting.RED));
                        return true;
                    }
                }
                String routeName = routeName(active, point.route());
                int number = point.index() + 1;
                sent(false, result -> flash(Component.translatable(lang + "orders.route_finished", routeName, number)));
                ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.FinishRoute(point.route(), point.index(), point.pos())));
                state.clearRouteSelection();
                return true;
            }
            case REMOVE_POINT -> {
                sent(false);
                ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.RemoveRoutePoint(point.route(), point.index(), point.pos())));
                return true;
            }
            case REMOVE_ROUTE -> {
                sent(false);
                ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.RemoveRoute(point.route())));
                return true;
            }
            case OTHER, START_ROUTE, INSERT -> {}
        }
        if (eval.invalid().isPresent()) {
            flash(Component.translatable(lang + "territory." + eval.invalid().get(), argument(eval.invalid().get())).withStyle(ChatFormatting.RED));
            return true;
        }
        switch (state.mode()) {
            case RECTANGLE, CIRCLE -> {
                if (hit == null && !(state.pending() && state.mode() == OrdersMode.CIRCLE)) {
                    flash(Component.translatable("message.guardvillagersgarrison.orders.aim"));
                } else if (!state.pending()) {
                    state.begin(hit.getBlockPos().getX(), hit.getBlockPos().getY(), hit.getBlockPos().getZ());
                } else if (!awaitingArea && eval.area() != null) {
                    sent(true);
                    ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.AddArea(eval.area())));
                }
            }
            case POST -> {
                if (eval.spot() == null) flash(Component.translatable("message.guardvillagersgarrison.orders.aim"));
                else {
                    // The spot is the one clicked; it is not looked at again once the prompt closes.
                    BlockPos spot = eval.spot().immutable();
                    String initial = Names.lowestFreeShown("Post", active.posts().stream().map(Post::name).toList());
                    mc.gui.setScreen(new NameScreen(Component.translatable("message.guardvillagersgarrison.orders.name_post"), initial, name -> {
                        sent(false);
                        ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.AddPost(spot, name)));
                    }));
                }
            }
            case PATROL -> {
                if (eval.spot() == null) flash(Component.translatable("message.guardvillagersgarrison.orders.aim"));
                else if (kind == PatrolClicks.Kind.INSERT) {
                    BlockPos spot = eval.spot().immutable();
                    UUID route = selected.route().id();
                    sent(false, result -> {
                        state.selectPoint(route, spot.getX(), spot.getY(), spot.getZ());
                        selectionGraceUntil = tick + AWAIT_TICKS;
                    });
                    ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory,
                            new OrdersAction.InsertRoutePoint(route, selected.index(), selected.pos(), spot)));
                } else {
                    BlockPos spot = eval.spot().immutable();
                    String initial = Names.lowestFreeShown("Route", active.routes().stream().map(PatrolRoute::name).toList());
                    mc.gui.setScreen(new NameScreen(Component.translatable("message.guardvillagersgarrison.orders.name_route"), initial, name -> {
                        sent(false, result -> {
                            startAt = spot;
                            startUntil = tick + AWAIT_TICKS;
                        });
                        ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.StartRoute(name, spot)));
                    }));
                }
            }
            case REMOVE -> {
                OrdersAction action = switch (eval.removal()) {
                    case null -> null;
                    case Removal.OfPost p -> new OrdersAction.RemovePost(p.post().id());
                    case Removal.OfArea a -> new OrdersAction.RemoveArea(a.entry().id());
                    case Removal.OfPatrolPoint p -> null;
                    case Removal.OfRoute r -> null;
                };
                if (action == null) flash(Component.translatable("message.guardvillagersgarrison.orders.nothing_there"));
                else {
                    sent(false);
                    ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, action));
                }
            }
        }
        return true;
    }

    /** A guard was right-clicked with the scroll: it waits for a route point click. */
    void onGuardClicked(UUID guard) {
        Held held = held();
        if (held == null || !held.ready()) return;
        state.rememberGuard(guard, tick);
    }

    /** The rename key: the aimed post or route point of the active territory gets a name prompt. */
    public void onRenameKey() {
        Minecraft mc = Minecraft.getInstance();
        Held held = held();
        if (mc.player == null || mc.level == null || mc.gui.screen() != null || held == null || !held.ready()) return;
        BlockHitResult hit = pick(1.0F);
        Removal found = hit == null ? null : Removal.find(held.active(), hit.getBlockPos().getX(), hit.getBlockPos().getY(), hit.getBlockPos().getZ());
        UUID territory = held.active().id();
        if (found instanceof Removal.OfPost p) {
            int index = held.active().posts().indexOf(p.post());
            mc.gui.setScreen(new NameScreen(Component.translatable("message.guardvillagersgarrison.orders.rename_post"),
                    DisplayNames.post(p.post().name(), index), name -> {
                        sent(false);
                        ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.RenamePost(p.post().id(), name)));
                    }));
        } else if (found instanceof Removal.OfPatrolPoint p) {
            var routes = held.active().routes();
            int index = 0;
            String current = "";
            for (int i = 0; i < routes.size(); i++) {
                if (routes.get(i).id().equals(p.route())) {
                    index = i;
                    current = routes.get(i).name();
                }
            }
            mc.gui.setScreen(new NameScreen(Component.translatable("message.guardvillagersgarrison.orders.rename_route"),
                    DisplayNames.route(current, index), name -> {
                        sent(false);
                        ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.RenameRoute(p.route(), name)));
                    }));
        } else {
            flash(Component.translatable("message.guardvillagersgarrison.orders.rename_nothing"));
        }
    }

    private void sent(boolean area) {
        sent(area, result -> {});
    }

    private void sent(boolean area, java.util.function.Consumer<ActionResultPayload> onSuccess) {
        answers.add(onSuccess);
        awaitingArea = area;
        awaitingUntil = tick + AWAIT_TICKS;
    }

    private void flash(Component message) {
        flash = message;
        flashUntil = tick + FLASH_TICKS;
        lastStatus = null;
    }

    // ---- server answers ------------------------------------------------------------------------------------

    @Override
    public void onActionResult(ActionResultPayload result) {
        java.util.function.Consumer<ActionResultPayload> then = answers.poll();
        if (then == null) return; // not an answer to one of our clicks
        boolean wasArea = awaitingArea;
        awaitingArea = false;
        if (result.success()) {
            if (wasArea) state.cancel();
            then.accept(result);
        } else {
            // The selection stays, so the player can adjust and click again.
            MutableComponent message = result.message().copy().withStyle(ChatFormatting.RED);
            flash(message);
        }
    }
}
