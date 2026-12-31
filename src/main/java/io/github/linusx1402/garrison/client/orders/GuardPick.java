package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.ai.MountClicks;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.client.highlight.GuardHighlight;
import io.github.linusx1402.garrison.command.HorseChoice;
import io.github.linusx1402.garrison.model.GuardNumber;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.CampAction;
import io.github.linusx1402.garrison.network.CampActionPayload;
import io.github.linusx1402.garrison.network.ClientCache;
import io.github.linusx1402.garrison.network.GuardAction;
import io.github.linusx1402.garrison.network.GuardActionPayload;
import io.github.linusx1402.garrison.network.GuardFocus;
import io.github.linusx1402.garrison.network.GuardFocusPayload;
import io.github.linusx1402.garrison.network.OrdersAction;
import io.github.linusx1402.garrison.network.OrdersActionPayload;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import io.github.linusx1402.garrison.rules.Footing;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The guard mode of the orders scroll: the aimed-at guard glows and a click selects it; while one is selected a click on a
 * post, route or area sends it there, a click on a horse makes it mount that horse, and sneak + click moves its home. The selection itself lives on the server.
 */
public final class GuardPick {
    /** The scroll selects guards from this many times the player's normal reach for entities. */
    private static final double SELECT_REACH = 2;
    private static final String LANG = "message.guardvillagersgarrison.orders.guard.";

    private final OrdersClient client;
    private final GuardSelection selection = new GuardSelection();
    /** Entity ids whose glow this mode holds. */
    private final Set<Integer> glowing = new HashSet<>();
    /** The slot of the scroll in hand (-1 = off hand); another one means it was put away. */
    private int slot = Integer.MIN_VALUE;
    /** A click of this mode was handled and the key is still down: its repeats must not act in the mode that follows. */
    private boolean useHeld;

    GuardPick(OrdersClient client) {
        this.client = client;
    }

    /** The selected guard while the scroll is in guard mode, else null. */
    public @Nullable GuardFocus focus() {
        UUID id = selection.guard();
        return id == null ? null : ClientCache.focus().filter(f -> f.guard().equals(id)).orElse(null);
    }

    /** The guard a click would select: under the crosshair, within {@link #SELECT_REACH}, with the scroll in the main hand. */
    public @Nullable Guard aimed() {
        Entity entity = aimedEntity();
        return freeSeat(entity) ? null : Mounts.guardBehind(entity);
    }

    /** A camel with one guard on it, aimed at while another guard on foot is selected: the click orders that guard onto the free seat. */
    boolean freeSeat(@Nullable Entity entity) {
        GuardFocus focus = focus();
        Minecraft mc = Minecraft.getInstance();
        if (focus == null || mc.level == null || mc.player.isShiftKeyDown()) return false;
        return MountClicks.sendsToFreeSeat(entity, mc.level.getEntity(focus.entityId()) instanceof Guard selected ? selected : null);
    }

    /** The horse (or a relative of it, to say why not) a click would send the selected guard to; it glows like a guard. */
    private @Nullable AbstractHorse aimedHorse() {
        // Sneak + click on a horse keeps its vanilla meaning.
        if (focus() == null || Minecraft.getInstance().player.isShiftKeyDown()) return null;
        Entity entity = aimedEntity();
        return entity instanceof AbstractHorse horse && (Mounts.guardBehind(horse) == null || freeSeat(horse)) ? horse : null;
    }

    private @Nullable Entity aimedEntity() {
        Minecraft mc = Minecraft.getInstance();
        OrdersClient.Held held = client.held();
        if (held == null || held.hand() != InteractionHand.MAIN_HAND || mc.player.isSpectator()) return null;
        if (mc.hitResult instanceof EntityHitResult hit) {
            return hit.getEntity().isAlive() && mc.player.isWithinEntityInteractionRange(hit.getEntity(), 0) ? hit.getEntity() : null;
        }
        // Sneak + click opens the guard's screen, which keeps the normal reach.
        return mc.player.isShiftKeyDown() ? null : farEntity(mc.player);
    }

    /** The entity under the crosshair beyond the normal reach; a block in front hides it. */
    private static @Nullable Entity farEntity(LocalPlayer player) {
        double reach = player.entityInteractionRange() * SELECT_REACH;
        Vec3 eye = player.getEyePosition();
        HitResult block = player.pick(reach, 1.0F, false);
        Vec3 end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
                EntitySelector.CAN_BE_PICKED, eye.distanceToSqr(end));
        return hit != null && hit.getEntity().isAlive() ? hit.getEntity() : null;
    }

    /** A guard is aimed at or selected: the drawing mode shows no preview. */
    boolean hidesMode() {
        return focus() != null || aimed() != null;
    }

    /** What the crosshair means for the selected guard. {@code homeSpot} and {@code refusal} only with MOVE_HOME. */
    public record Aim(OrdersClient.Held held, GuardFocus guard, @Nullable BlockHitResult hit, GuardClicks.Target target, GuardClicks.Kind kind,
                      @Nullable BlockPos homeSpot, @Nullable Component refusal) {}

    /** Null when no guard is selected, or a guard or horse is aimed at. */
    public @Nullable Aim aim(float partial) {
        GuardFocus guard = focus();
        OrdersClient.Held held = client.held();
        Minecraft mc = Minecraft.getInstance();
        if (guard == null || held == null || mc.level == null || aimed() != null || aimedHorse() != null) return null;
        BlockHitResult hit = client.pick(partial);
        GuardClicks.Target target = GuardClicks.Target.NONE;
        if (hit != null && held.ready()) {
            BlockPos at = Footing.lowerHalf(mc.level, hit.getBlockPos());
            target = GuardClicks.target(Removal.find(held.active(), at.getX(), at.getY(), at.getZ()), held.active(),
                    ClientCache.orders().assigned(), guard);
        }
        GuardClicks.Kind kind = GuardClicks.decide(mc.player.isShiftKeyDown(), hit != null, guard.loaded(), held.ready(), held.drawsCamp(),
                guard.orders(), target);
        if (kind != GuardClicks.Kind.MOVE_HOME) return new Aim(held, guard, hit, target, kind, null, null);
        BlockPos spot = Footing.spotFor(mc.level, hit.getBlockPos()).immutable();
        return new Aim(held, guard, hit, target, kind, spot, homeRefusal(mc.player, mc.level, guard, spot));
    }

    /** Why the home cannot be moved to the spot, as far as the client knows; the server also checks the settlement's reach. */
    private static @Nullable Component homeRefusal(LocalPlayer player, ClientLevel level, GuardFocus guard, BlockPos spot) {
        if (guard.role() == GuardRole.STAY) return Component.translatable("message.guardvillagersgarrison.order.home_stay");
        Optional<String> invalid = ClientChecks.checkSpot(spot.getX(), spot.getY(), spot.getZ(), 0, Integer.MAX_VALUE,
                Math.sqrt(player.distanceToSqr(spot.getX() + 0.5, spot.getY() + 0.5, spot.getZ() + 0.5)), level.getMinY(), level.getMaxY());
        if (invalid.isEmpty()) invalid = Footing.check(level, spot);
        return invalid.map(key -> (Component) Component.translatable(ClientChecks.langKey(key))).orElse(null);
    }

    // ---- per tick ------------------------------------------------------------------------------------------

    void tick(OrdersClient.@Nullable Held held) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.keyUse.isDown()) useHeld = false;
        int now = held == null ? Integer.MIN_VALUE : held.hand() == InteractionHand.OFF_HAND ? -1 : mc.player.getInventory().getSelectedSlot();
        if (now != slot || held == null) leave();
        slot = now;
        if (selection.resend(client.tick())) send(new GuardFocusPayload(Optional.empty()));

        Set<Integer> glow = new HashSet<>();
        Guard aimed = aimed();
        if (aimed != null) addTogether(glow, aimed);
        AbstractHorse horse = aimedHorse();
        if (horse != null) glow.add(horse.getId());
        GuardFocus focus = focus();
        if (focus != null && focus.loaded()) {
            glow.add(focus.entityId());
            if (mc.level.getEntity(focus.entityId()) instanceof Guard selected) addTogether(glow, selected);
        }
        glowing.removeIf(id -> {
            if (glow.contains(id)) return false;
            GuardHighlight.release(id);
            return true;
        });
        glow.forEach(GuardHighlight::hold);
        glowing.addAll(glow);
    }

    /** A guard on a mount lights up with the mount and every guard on it. */
    private static void addTogether(Set<Integer> glow, Guard guard) {
        for (Entity e : MountClicks.highlightSet(guard)) glow.add(e.getId());
    }

    void reset() {
        selection.reset();
        glowing.forEach(GuardHighlight::release);
        glowing.clear();
        slot = Integer.MIN_VALUE;
        useHeld = false;
    }

    /** The status line while a guard is aimed at or selected, else null. */
    @Nullable Component status() {
        Guard aimed = aimed();
        if (aimed != null) {
            boolean selected = aimed.getUUID().equals(selection.guard());
            return line(name(aimed), Component.translatable(LANG + (selected ? "selected" : "select")));
        }
        AbstractHorse horse = aimedHorse();
        if (horse != null) {
            Component name = Component.literal(name(focus()));
            Component refusal = horseRefusal(focus(), horse);
            return refusal != null ? line(name, refusal).withStyle(ChatFormatting.RED) : line(name, Component.translatable(LANG + "mount"));
        }
        Aim aim = aim(1.0F);
        if (aim == null) return null;
        Component name = Component.literal(name(aim.guard()));
        Component refusal = refusal(aim);
        if (refusal != null) return line(name, refusal).withStyle(ChatFormatting.RED);
        GuardClicks.Target at = aim.target();
        return line(name, switch (aim.kind()) {
            case ASSIGN_POST -> Component.translatable(LANG + "post", at.name());
            case ASSIGN_ROUTE -> Component.translatable(LANG + "route", at.name(), at.guards());
            case ASSIGN_AREA -> aim.held().drawsCamp() ? Component.translatable(LANG + "camp_area", at.guards())
                    : Component.translatable(LANG + "area", at.name(), at.guards());
            case MOVE_HOME -> Component.translatable(LANG + "home");
            default -> Component.translatable(LANG + (!aim.guard().loaded() ? "idle_unloaded" : aim.held().ready() ? "idle" : "idle_no_places"));
        });
    }

    private static net.minecraft.network.chat.MutableComponent line(Component name, Component text) {
        return Component.translatable("message.guardvillagersgarrison.orders.status", name, text);
    }

    /** The text of a click that does nothing at the aimed place; null when it does something, or nothing is there. */
    private static @Nullable Component refusal(Aim aim) {
        return switch (aim.kind()) {
            case NOT_LOADED -> Component.translatable(LANG + "not_loaded");
            case DENIED -> Component.translatable("message.guardvillagersgarrison.order.denied");
            case POST_TAKEN -> Component.translatable(LANG + "post_taken", aim.target().name(), aim.target().holder());
            case ROUTE_SHORT -> Component.translatable("message.guardvillagersgarrison.order.route_too_short");
            case MOVE_HOME -> aim.refusal();
            default -> null;
        };
    }

    /** "Ulf #2"; a guard without a name is called "Guard". */
    static String name(GuardFocus guard) {
        String name = guard.name().isBlank() ? GuardEntityType.GUARD.get().getDescription().getString() : guard.name();
        return GuardNumber.label(name, guard.assignment().number());
    }

    private static Component name(Guard guard) {
        return Component.literal(GuardNumber.label(guard.getName().getString(), ClientCache.guardNumber(guard.getId())));
    }

    // ---- input ---------------------------------------------------------------------------------------------

    /** Right-click on a guard: asks the server to select it. The answer ({@link #onView}) starts the guard mode. */
    void onGuardClicked(Guard guard) {
        UUID id = guard.getUUID();
        if (id.equals(selection.guard()) || client.selecting(id)) return;
        useHeld = true;
        selection.onSelect();
        client.sentSelect(id);
        send(new GuardFocusPayload(Optional.of(id)));
    }

    /** A click on a guard beyond the normal reach, which the game doesn't report as a click on an entity; false when there is none. */
    boolean onFarGuard() {
        Guard guard = aimed();
        if (guard == null) return false;
        useHeld = true;
        onGuardClicked(guard);
        return true;
    }

    /** Why the guard cannot mount the horse, as far as the client knows; the server also checks its owner and other guards. */
    private static @Nullable Component horseRefusal(GuardFocus guard, AbstractHorse horse) {
        if (!guard.loaded()) return Component.translatable(LANG + "not_loaded");
        if (!CommandPolicy.Order.MOUNT.in(guard.orders())) return Component.translatable(LANG + "no_mount");
        Minecraft mc = Minecraft.getInstance();
        Guard live = mc.level.getEntity(guard.entityId()) instanceof Guard g ? g : null;
        if (live != null && live.getVehicle() == horse) return Component.translatable("message.guardvillagersgarrison.order.horse_already_ridden");
        HorseChoice.Exclusion exclusion = HorseChoice.visibleExclusion(live, horse, mc.player);
        return exclusion == null ? null : Component.translatable("message.guardvillagersgarrison.order." + exclusion.refusal());
    }

    /** A click on a horse while a guard is selected, instead of opening or riding the horse; false when there is none. */
    boolean onHorse() {
        AbstractHorse horse = aimedHorse();
        if (horse == null) return false;
        GuardFocus guard = focus();
        useHeld = true;
        Component refusal = horseRefusal(guard, horse);
        if (refusal != null) {
            client.flash(refusal.copy().withStyle(ChatFormatting.RED));
            return true;
        }
        client.sent(false, result -> {
            if (guard.guard().equals(selection.guard())) leave();
            client.flash(Component.translatable(LANG + "mounting", name(guard)).withStyle(ChatFormatting.GREEN));
        });
        send(new GuardActionPayload(guard.entityId(), Optional.empty(), new GuardAction.MountHorse(horse.getUUID())));
        return true;
    }

    /** The use key is still down from a click of this mode. */
    boolean usedUp() {
        return useHeld;
    }

    /** A click on a block or the air while a guard is selected; false when it is not ours (no guard, or a board in reach). */
    boolean onUse(float partial) {
        Minecraft mc = Minecraft.getInstance();
        Aim aim = aim(partial);
        if (aim == null) return false;
        if (!mc.player.isShiftKeyDown() && mc.hitResult instanceof BlockHitResult reach && reach.getType() == HitResult.Type.BLOCK
                && mc.level.getBlockState(reach.getBlockPos()).getBlock() instanceof GarrisonBoardBlock) {
            return false;
        }
        useHeld = true;
        Component refusal = refusal(aim);
        if (refusal != null) {
            client.flash(refusal.copy().withStyle(ChatFormatting.RED));
            return true;
        }
        UUID guard = aim.guard().guard();
        UUID place = aim.target().id();
        switch (aim.kind()) {
            case EXIT -> leave();
            case NO_PLACES -> client.flash(Component.translatable(LANG + "no_places").withStyle(ChatFormatting.RED));
            case NOTHING -> client.flash(Component.translatable(LANG + "nothing_there"));
            case MOVE_HOME -> {
                client.sent(false, result -> client.flash(Component.translatable(LANG + "home_moved", name(aim.guard())).withStyle(ChatFormatting.GREEN)));
                send(new GuardActionPayload(aim.guard().entityId(), Optional.empty(), new GuardAction.MoveHome(guard, aim.homeSpot())));
            }
            case ASSIGN_POST -> assign(aim, new OrdersAction.AssignPost(guard, place), Optional.of(place));
            case ASSIGN_ROUTE -> {
                if (aim.held().drawsCamp()) {
                    client.sent(false, result -> assigned(guard, result));
                    send(new CampActionPayload(new CampAction.AssignRoute(guard)));
                } else assign(aim, new OrdersAction.AssignRoute(guard, place), Optional.empty());
            }
            case ASSIGN_AREA -> assign(aim, new OrdersAction.AssignArea(guard), Optional.empty());
            case NOT_LOADED, DENIED, POST_TAKEN, ROUTE_SHORT -> {}
        }
        return true;
    }

    /** Sends the order; the guard stays selected until the server says it worked. */
    private void assign(Aim aim, OrdersAction action, Optional<UUID> campPost) {
        UUID guard = aim.guard().guard();
        client.sent(false, result -> assigned(guard, result));
        send(aim.held().drawsCamp() ? new CampActionPayload(new CampAction.AssignGuard(guard, campPost))
                : new OrdersActionPayload(aim.held().active().id(), action));
    }

    private void assigned(UUID guard, ActionResultPayload result) {
        if (guard.equals(selection.guard())) leave();
        client.showDone(result.message());
    }

    /** Ends the guard mode, if it is on; the drawing mode is back at once. */
    boolean leave() {
        if (!selection.leave(client.tick())) return false;
        send(new GuardFocusPayload(Optional.empty()));
        client.clearFlash();
        return true;
    }

    private static void send(CustomPacketPayload payload) {
        ClientPacketDistributor.sendToServer(payload);
    }

    /** The server's selection changed (from a click here or a screen), or ended. Returns true when the guard mode starts. */
    boolean onView(Optional<GuardFocus> view) {
        return selection.onView(view.map(GuardFocus::guard).orElse(null));
    }
}
