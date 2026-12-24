package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.command.GuardAccess;
import io.github.linusx1402.garrison.menu.GuardMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Opens the guard screen (gear slots plus the orders card) for a player who right-clicked a guard. It replaces the base
 * mod's inventory screen, which never opens (see {@code GuardMixin}). Everyone in reach gets the screen; who may change
 * the gear is decided by {@link GuardAccess#mayEditGear}, on the server, again on every click ({@link GuardMenu}).
 */
public final class GuardScreens {
    private GuardScreens() {}

    public static void open(ServerPlayer player, Guard guard) {
        if (!ServerHandlers.admit(player)) return;
        if (!guard.isAlive() || player.level() != guard.level()) return;
        if (player.distanceToSqr(guard) > NetLimits.GUARD_REACH * NetLimits.GUARD_REACH) {
            GarrisonNetwork.actionBar(player, ServerHandlers.reason("too_far"));
            return;
        }
        boolean editable = GuardAccess.mayEditGear(player, guard);
        GuardOrdersSnapshot snapshot = SnapshotFactory.orders(player, guard);
        player.openMenu(new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.translatable("screen.guardvillagersgarrison.guard.title");
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player p) {
                return new GuardMenu(containerId, inventory, guard, editable, snapshot);
            }

            @Override
            public void writeClientSideData(AbstractContainerMenu menu, RegistryFriendlyByteBuf buf) {
                GuardMenu.write(buf, guard, editable, snapshot);
            }
        });
        OrdersSync.trackGuard(player, guard);
    }
}
