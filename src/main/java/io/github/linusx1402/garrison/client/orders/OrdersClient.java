package io.github.linusx1402.garrison.client.orders;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.OrdersAction;
import io.github.linusx1402.garrison.network.OrdersActionPayload;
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
    private int outstanding;
    private @Nullable Area tickArea;

    private OrdersClient() {}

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
                       @Nullable Removal removal, Optional<String> invalid) {}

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
                return new Eval(held, hit, area, null, null, invalid);
            }
            case POST, PATROL -> {
                if (block == null) return new Eval(held, hit, null, null, null, Optional.empty());
                BlockPos spot = block.above();
                boolean post = state.mode() == OrdersMode.POST;
                Optional<String> invalid = ClientChecks.checkSpot(spot.getX(), spot.getY(), spot.getZ(),
                        post ? territory.posts().size() : territory.patrol().size(),
                        post ? Limits.POSTS_PER_TERRITORY : Limits.PATROL_POINTS,
                        Math.sqrt(mc.player.distanceToSqr(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5)),
                        level.getMinY(), level.getMaxY());
                if (invalid.isEmpty()) invalid = standingRoom(level, spot);
                if (invalid.isEmpty() && post && territory.posts().stream().anyMatch(p -> p.pos().equals(spot))) {
                    invalid = Optional.of("duplicate_spot");
                }
                return new Eval(held, hit, null, spot, null, invalid);
            }
            case REMOVE -> {
                Removal removal = block == null ? null : Removal.find(territory, block.getX(), block.getY(), block.getZ());
                return new Eval(held, hit, null, null, removal, Optional.empty());
            }
        }
        return null;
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
            outstanding = 0;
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

    /** The shape the aimed-at click would make, as of the last tick; the scan cache scans it first. */
    @Nullable Area candidateArea() {
        return tickArea;
    }

    private Component status(Held held, @Nullable Eval eval) {
        if (!held.ready()) return Component.translatable("message.guardvillagersgarrison.orders.hint");
        Component mode = Component.translatable(state.mode().translationKey());
        if (eval != null && eval.invalid().isPresent()) {
            return Component.translatable("message.guardvillagersgarrison.orders.invalid", mode,
                    Component.translatable("message.guardvillagersgarrison.territory." + eval.invalid().get())).withStyle(ChatFormatting.RED);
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
            case PATROL -> Component.translatable(base + "patrol", held.active().patrol().size() + 1);
            case REMOVE -> removalText(eval == null ? null : eval.removal());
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

    private static Component removalText(@Nullable Removal removal) {
        String base = "message.guardvillagersgarrison.orders.status.";
        return switch (removal) {
            case null -> Component.translatable(base + "remove_none");
            case Removal.OfPost p -> Component.translatable(base + "remove_post");
            case Removal.OfPatrolPoint p -> Component.translatable(base + "remove_patrol", p.index() + 1);
            case Removal.OfArea a -> Component.translatable(base + "remove_area");
        };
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
        if (sneaking) {
            state.cancel();
            return true;
        }
        Eval eval = evaluate(partial);
        if (eval == null) return true;
        if (eval.invalid().isPresent()) {
            flash(Component.translatable("message.guardvillagersgarrison.territory." + eval.invalid().get()).withStyle(ChatFormatting.RED));
            return true;
        }
        UUID territory = held.active().id();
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
                    int number = held.active().posts().size() + 1;
                    mc.gui.setScreen(new NameScreen(Component.translatable("message.guardvillagersgarrison.orders.name_post"), "Post " + number, name -> {
                        sent(false);
                        ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.AddPost(spot, name)));
                    }));
                }
            }
            case PATROL -> {
                if (eval.spot() == null) flash(Component.translatable("message.guardvillagersgarrison.orders.aim"));
                else {
                    sent(false);
                    ClientPacketDistributor.sendToServer(new OrdersActionPayload(territory, new OrdersAction.StartRoute("", eval.spot())));
                }
            }
            case REMOVE -> {
                OrdersAction action = switch (eval.removal()) {
                    case null -> null;
                    case Removal.OfPost p -> new OrdersAction.RemovePost(p.post().id());
                    case Removal.OfPatrolPoint p -> new OrdersAction.RemoveRoutePoint(p.route(), p.index(), p.pos());
                    case Removal.OfArea a -> new OrdersAction.RemoveArea(a.entry().id());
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
        outstanding++;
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
        if (outstanding == 0) return; // not an answer to one of our clicks
        outstanding--;
        boolean wasArea = awaitingArea;
        awaitingArea = false;
        if (result.success()) {
            if (wasArea) state.cancel();
        } else {
            // The selection stays, so the player can adjust and click again.
            MutableComponent message = result.message().copy().withStyle(ChatFormatting.RED);
            flash(message);
        }
    }
}
