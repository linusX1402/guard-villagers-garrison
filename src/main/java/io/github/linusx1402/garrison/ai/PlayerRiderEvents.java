package io.github.linusx1402.garrison.ai;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.BackSeat;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import io.github.linusx1402.garrison.registry.ModAttachments;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A player on a mount with a guard. Boarding is refused unless the player may command the seated guard. While the player
 * is in front, the guard behind is the gunner and follows him (the same state a Follow order gives). When the player is
 * gone (gets off, disconnects, dies), the guard moves to the front and follows as a mounted guard. The state changes run
 * from the guard's own tick, so they hold for every way a player can arrive or leave, and after a chunk reload.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class PlayerRiderEvents {
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    private static final String DENIED = "message.guardvillagersgarrison.order.horse_player_denied";
    /** How often a guard alone in front with the gunner flag looks for its driver, in ticks. */
    private static final int ORPHAN_CHECK_TICKS = 20;

    /** Players that were put back on a mount by the login itself; checked on their first tick (see {@link #onPlayerTick}). */
    private static final Set<UUID> LOGIN_BOARDED = ConcurrentHashMap.newKeySet();

    private PlayerRiderEvents() {}

    /**
     * A player on a mount that carries a guard gets off before the save: camel and guard then stay in the world (the
     * guard drives on its own) and the camel is not lost if the player may no longer command the guard at the next login.
     */
    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LOGIN_BOARDED.remove(event.getEntity().getUUID());
        if (!(event.getEntity() instanceof ServerPlayer player) || !(player.getVehicle() instanceof AbstractHorse mount)) return;
        for (Entity passenger : mount.getPassengers()) {
            if (passenger instanceof Guard) {
                player.stopRiding();
                return;
            }
        }
    }

    /** A player saved on a mount with a guard before this rule: put off on his first tick if he may not command the guard. */
    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (LOGIN_BOARDED.isEmpty() || !(event.getEntity() instanceof ServerPlayer player) || !LOGIN_BOARDED.remove(player.getUUID())) return;
        if (player.getVehicle() instanceof AbstractHorse mount && !mayRideWith(player, mount)) {
            player.stopRiding();
            player.sendSystemMessage(Component.translatable(DENIED), true);
        }
    }

    /** N3: the right to give the Mount order to every guard seated on it. */
    public static boolean mayRideWith(ServerPlayer player, AbstractHorse mount) {
        for (Entity passenger : mount.getPassengers()) {
            if (passenger instanceof Guard guard && !Authority.mayOrder(player, guard, Order.MOUNT)) return false;
        }
        return true;
    }

    /** The refusal message, shown above the hotbar. */
    public static void refuse(ServerPlayer player) {
        player.sendSystemMessage(Component.translatable(DENIED), true);
    }

    /** A player may sit on a guard's mount only if he may command every guard on it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onPlayerBoards(EntityMountEvent event) {
        if (!event.isMounting() || event.isCanceled() || event.getLevel().isClientSide()
                || !(event.getEntityMounting() instanceof ServerPlayer player)
                || !(event.getEntityBeingMounted() instanceof AbstractHorse mount)) return;
        if (player.tickCount == 0) {
            // Vanilla puts a player back on his mount while the login is still running: judge him on his first tick.
            if (mount.getPassengers().stream().anyMatch(Guard.class::isInstance)) LOGIN_BOARDED.add(player.getUUID());
            return;
        }
        if (!mayRideWith(player, mount)) {
            event.setCanceled(true);
            player.sendSystemMessage(Component.translatable(DENIED), true);
        }
    }

    @SubscribeEvent
    static void onGuardTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Guard guard) || !(guard.level() instanceof ServerLevel level)
                || !(guard.getVehicle() instanceof AbstractHorse mount) || !Seats.ridesLinkedMount(guard)) return;
        MountLink link = Mounts.link(guard);
        Entity first = mount.getFirstPassenger();
        DutyState state = DutyState.of(guard);
        if (first instanceof Player player) {
            // Saved on the camel and not judged yet (first tick of his login): he is no leader until he passes the check.
            if (LOGIN_BOARDED.contains(player.getUUID())) return;
            // A player took the front seat: the guard behind him follows him, once per player (whatever its flag, also
            // after a steering stand-in), so a later Stop following order is not undone.
            if (!link.gunner()) guard.setData(ModAttachments.MOUNT, link.withGunner(true));
            if (!player.getUUID().equals(state.frontPlayer())) {
                state.setFrontPlayer(player.getUUID());
                BackSeat.boarded(guard, player);
                LOGGER.debug("Guard {} is the gunner of player {}", guard.getUUID(), player.getUUID());
            }
            return;
        }
        if (state.frontPlayer() != null) state.setFrontPlayer(null);
        if (first == guard && link.gunner() && guard.tickCount % ORPHAN_CHECK_TICKS == 0 && isOrphan(guard, mount, level)) {
            // Nobody in front of it any more and nobody coming back: it drives, with the follow state it has.
            guard.setData(ModAttachments.MOUNT, link.withGunner(false).withWants(true).withUnseatedAt(0L));
            Mounts.ensureModifiers(guard);
            Rosters.update(guard);
            LOGGER.debug("Guard {} drives the camel after its front rider left", guard.getUUID());
        }
    }

    /**
     * A guard in front that is still marked as gunner. It is the stand-in for an unseated driver only while that driver
     * can still come back: a guard linked to the same mount that still wants back on it, loaded nearby. A guard that was following a player has
     * lost him instead.
     */
    private static boolean isOrphan(Guard guard, AbstractHorse mount, ServerLevel level) {
        // Somebody expected back always decides: a follow state alone (the bell, an old order) does not promote it early.
        return Seats.absentDriver(mount).filter(other -> other != guard).isEmpty();
    }
}
