package io.github.linusx1402.garrison.ai;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.BackSeat;
import io.github.linusx1402.garrison.model.MountLink;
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

    private PlayerRiderEvents() {}

    /** A player may sit on a guard's mount only if he may command every guard on it. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onPlayerBoards(EntityMountEvent event) {
        if (!event.isMounting() || event.isCanceled() || event.getLevel().isClientSide()
                || !(event.getEntityMounting() instanceof ServerPlayer player)
                || !(event.getEntityBeingMounted() instanceof AbstractHorse mount)) return;
        for (Entity passenger : mount.getPassengers()) {
            if (passenger instanceof Guard guard && Authority.allowed(player, guard) == 0) {
                event.setCanceled(true);
                player.sendSystemMessage(Component.translatable(DENIED), true);
                return;
            }
        }
    }

    @SubscribeEvent
    static void onGuardTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Guard guard) || !(guard.level() instanceof ServerLevel level)
                || !(guard.getVehicle() instanceof AbstractHorse mount) || !Seats.ridesLinkedMount(guard)) return;
        MountLink link = Mounts.link(guard);
        Entity first = mount.getFirstPassenger();
        if (first instanceof Player player) {
            // A player took the front seat: the guard that sat there is behind him now.
            if (!link.gunner()) {
                guard.setData(ModAttachments.MOUNT, link.withGunner(true));
                BackSeat.boarded(guard, player);
                LOGGER.debug("Guard {} is the gunner of player {}", guard.getUUID(), player.getUUID());
            }
        } else if (first == guard && link.gunner() && guard.tickCount % ORPHAN_CHECK_TICKS == 0 && isOrphan(guard, mount, level)) {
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
        if (guard.isFollowing() && guard.getData(ModAttachments.GUARD_DUTY).leader().isPresent()) return true;
        double radius = Math.max(64.0, 2.0 * GarrisonConfig.MOUNT_SEARCH_RADIUS.get());
        for (Guard other : level.getEntitiesOfClass(Guard.class, mount.getBoundingBox().inflate(radius))) {
            if (other != guard && other.isAlive() && Mounts.link(other).wantsMount() && Mounts.link(other).horse().filter(mount.getUUID()::equals).isPresent()) return false;
        }
        return true;
    }
}
