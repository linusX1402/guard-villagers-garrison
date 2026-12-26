package io.github.linusx1402.garrison.ai;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Takes the mounted-guard speed modifiers off a horse once its guard has left it. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class MountEvents {
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();

    private MountEvents() {}

    /** Lowest priority, so a listener that cancels the dismount is seen first; only the guard's own linked horse is touched. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onMount(EntityMountEvent event) {
        if (!event.isDismounting() || event.getLevel().isClientSide() || event.isCanceled()) return;
        if (event.getEntityMounting() instanceof Guard guard && event.getEntityBeingMounted() instanceof AbstractHorse horse
                && Mounts.link(guard).horse().filter(horse.getUUID()::equals).isPresent()) {
            // Before the dismount: still on its own mount. Our own dismount (the Dismount order) cleared wantsMount first.
            MountLink link = Mounts.link(guard);
            if (link.wantsMount() && guard.isAlive() && horse.isAlive() && !horse.isRemoved() && Mounts.ridesOwnMount(guard)) {
                guard.setData(ModAttachments.MOUNT, link.withUnseatedAt(guard.level().getGameTime()));
                LOGGER.debug("Guard {} was unseated from its horse", guard.getUUID());
            }
            Mounts.removeModifiers(horse);
            // The horse would finish the leg it was sent on (follow, duty); a remount needs it close.
            horse.getNavigation().stop();
        }
    }

    /**
     * A dead horse is no longer anyone's mount: loaded guards nearby that are linked to it go on foot and stay there
     * until a Mount order. A far or unloaded guard keeps a stale (harmless) link and drops it the next time it looks
     * for its horse. Lowest priority and skipped when canceled, so a totem or another mod's cancel keeps the link.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onHorseDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof AbstractHorse horse) || !(horse.level() instanceof ServerLevel level)) return;
        double radius = Math.max(64.0, 2.0 * GarrisonConfig.MOUNT_SEARCH_RADIUS.get());
        for (Guard guard : level.getEntitiesOfClass(Guard.class, horse.getBoundingBox().inflate(radius))) {
            if (Mounts.link(guard).horse().filter(horse.getUUID()::equals).isPresent()) {
                guard.setData(ModAttachments.MOUNT, MountLink.EMPTY);
                LOGGER.debug("Guard {} lost its horse", guard.getUUID());
            }
        }
    }

    /** A horse loads without its rider's modifiers being saved (they are transient); one without a guard on it gets none. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof AbstractHorse horse)) return;
        if (horse.getPassengers().stream().noneMatch(p -> p instanceof Guard)) Mounts.removeModifiers(horse);
    }
}
