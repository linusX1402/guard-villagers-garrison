package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.MountClicks;
import io.github.linusx1402.garrison.ai.PlayerRiderEvents;
import io.github.linusx1402.garrison.network.GuardScreens;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.registry.ModItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Two gestures on a guard, decided on the server and mirrored on the client so the swing and the base mod's own
 * click behave the same on both sides:
 * <ul>
 *   <li>orders scroll in the main hand, not sneaking: select the guard. The client asks for it with a {@code GuardFocusPayload};
 *       the click itself is only consumed here, and changes nothing about the guard;</li>
 *   <li>any other click on a guard (sneaking or not, any item except a lead, name tag or spawn egg): open the guard screen,
 *       gear slots and orders card in one. The base mod's inventory never opens ({@code GuardMixin}).</li>
 * </ul>
 * A horse with a guard as its first passenger counts as that guard in all of the above, so its inventory never opens and
 * the player cannot mount it. A camel keeps its own interaction: a click gets on (a free seat), feeds it, or with sneaking
 * opens its inventory, and only the orders scroll turns the camel into its driver. The inventory opens only for a player who
 * may command every guard on the camel (as boarding does), so nobody takes the saddle.
 * Lead, name tag, spawn egg and villagers pass through, so leashing, naming and villager
 * conversion are untouched.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class GuardInteractionEvents {
    private GuardInteractionEvents() {}

    enum Gesture { SELECT, SCREEN, NONE }

    /** {@code clicked}: the guard itself or the horse it rides; the leash checks are about the clicked entity. */
    static Gesture gesture(Player player, Mob clicked) {
        ItemStack held = player.getMainHandItem();
        boolean orders = held.is(ModItems.ORDERS_SCROLL.get());
        if (orders && !player.isShiftKeyDown()) return Gesture.SELECT;
        // Vanilla drops a lead when its holder clicks the mob, and shears cut a lead; both come after this event.
        if (clicked.getLeashHolder() == player) return Gesture.NONE;
        if (clicked.isLeashed() && held.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHEARS_HARVEST)) return Gesture.NONE;
        // Items with their own entity interaction keep it: vanilla Mob.interact leashes, names and spawns before the guard sees the click.
        if (held.is(Items.LEAD) || held.is(Items.NAME_TAG) || held.getItem() instanceof SpawnEggItem) return Gesture.NONE;
        return Gesture.SCREEN;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        Player player = event.getEntity();
        boolean scroll = player.getMainHandItem().is(ModItems.ORDERS_SCROLL.get()) && !player.isShiftKeyDown();
        Guard guard = MountClicks.guardClicked(event.getTarget(), scroll);
        if (guard == null) {
            guardedCamelClick(event, player);
            return;
        }
        Gesture gesture = gesture(player, (Mob) event.getTarget());
        if (gesture == Gesture.NONE) return;
        event.setCanceled(true);
        if (player.level().isClientSide()) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
        if (player instanceof ServerPlayer serverPlayer) handle(serverPlayer, guard, gesture);
    }

    /** A camel with guards, clicked without the scroll: vanilla decides, except that a stranger cannot open the inventory. */
    private static void guardedCamelClick(PlayerInteractEvent.EntityInteract event, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer) || !MountClicks.isGuardedCamel(event.getTarget()) || !player.isShiftKeyDown()) return;
        if (PlayerRiderEvents.mayRideWith(serverPlayer, (net.minecraft.world.entity.animal.equine.AbstractHorse) event.getTarget())) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
        PlayerRiderEvents.refuse(serverPlayer);
    }

    static void handle(ServerPlayer player, Guard guard, Gesture gesture) {
        switch (gesture) {
            case SELECT -> {} // the client asks for the selection with a GuardFocusPayload
            case SCREEN -> GuardScreens.open(player, guard);
            case NONE -> {}
        }
    }
}
