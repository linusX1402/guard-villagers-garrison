package io.github.linusx1402.garrison.ai;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.PairOrders;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import io.github.linusx1402.garrison.rules.HandOver;
import io.github.linusx1402.garrison.rules.RemountRules;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * After an unordered unseat, walks the guard back to its own horse and mounts it again, inside the window of
 * {@code remountTimeoutTicks} counted from the unseat. Outside the window, or with the horse out of reach, it gives up
 * silently (debug log only) and the guard stays on foot until ordered to mount. Loaded horses only, no chunk is loaded.
 */
public final class RemountGoal extends Goal {
    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    private static final double MOUNT_DISTANCE = 2.0;
    private static final double WALK_SPEED = 0.8;

    private final Guard guard;

    public RemountGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (RetreatState.isRetreating(guard)) return false;
        MountLink link = Mounts.link(guard);
        if (!link.wantsMount() || link.unseatedAt() <= 0) return false;
        // A window that ran out while the guard fought (or was busy) ends the wish, even though the goal could not run.
        if (!RemountRules.inWindow(guard.level().getGameTime(), link.unseatedAt(), GarrisonConfig.REMOUNT_TIMEOUT_TICKS.get())) {
            clearWish("window passed");
            return false;
        }
        if (guard.getTarget() != null || guard.getVehicle() != null || MountGoal.target(guard) != null) return false;
        return horse(link) != null;
    }

    @Override
    public boolean canContinueToUse() {
        MountLink link = Mounts.link(guard);
        return link.wantsMount() && link.unseatedAt() > 0 && guard.getTarget() == null && guard.getVehicle() == null
                && MountGoal.target(guard) == null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
    }

    @Override
    public void tick() {
        MountLink link = Mounts.link(guard);
        if (!link.wantsMount() || link.unseatedAt() <= 0) return;
        if (!RemountRules.inWindow(guard.level().getGameTime(), link.unseatedAt(), GarrisonConfig.REMOUNT_TIMEOUT_TICKS.get())) {
            giveUp("window passed");
            return;
        }
        AbstractHorse horse = horse(link);
        if (horse == null) {
            giveUp("horse gone or out of reach");
            return;
        }
        // Somebody rides it: leave its navigation to the rider.
        if (horse.getPassengers().isEmpty()) horse.getNavigation().stop();
        // A gunner only takes the back seat: with nobody in front it waits (the window still runs) and never steals the front.
        boolean waiting = link.gunner() && horse.getPassengers().isEmpty();
        if (!waiting && guard.distanceTo(horse) <= MOUNT_DISTANCE) {
            // Before riding: afterwards getNavigation() is the horse's, and the guard's own path would stay alive.
            guard.getNavigation().stop();
            if (guard.startRiding(horse)) {
                guard.setData(ModAttachments.MOUNT, Mounts.link(guard).withUnseatedAt(0L));
                // Its own gunner has been steering since the unseat: the driver gets the front seat back, with its duty.
                if (!link.gunner()) PairOrders.driverReturned(guard);
                Mounts.ensureModifiers(guard);
            } else if (!(horse.getFirstPassenger() instanceof Guard)) {
                // the base mod adds its speed before it knows whether the guard gets on
                Mounts.removeModifiers(horse);
            }
            // a failed mount, e.g. the boarding cooldown right after an unseat, is retried until the window/timeout ends
            return;
        }
        if (waiting) return;
        guard.getLookControl().setLookAt(horse);
        if (guard.getNavigation().isDone() || guard.tickCount % 10 == 0) {
            guard.getNavigation().moveTo(horse, WALK_SPEED);
        }
    }

    /** The linked horse if it is loaded, alive, free and close enough; otherwise null. */
    private @Nullable AbstractHorse horse(MountLink link) {
        return horse(guard, link);
    }

    static @Nullable AbstractHorse horse(Guard guard, MountLink link) {
        if (link.horse().isEmpty() || !(guard.level() instanceof ServerLevel level)) return null;
        if (!(level.getEntity(link.horse().get()) instanceof AbstractHorse horse)) return null;
        if (!horse.isAlive() || horse.isRemoved() || !horse.isSaddled()) return null;
        // A driver needs it empty, or with only its own gunner steering; a gunner also takes it with one rider in front.
        int riders = horse.getPassengers().size();
        boolean ownGunner = riders == 1 && Seats.expectedBack(guard, horse) && horse.getFirstPassenger() instanceof Guard g && Seats.steersForDriver(g);
        if (riders > (link.gunner() ? 1 : 0) && !ownGunner) return null;
        // Behind one rider only if it is somebody it may sit behind (as when boarding: rule B, and the rights on both).
        if (link.gunner() && riders == 1 && !mayRemountBehind(guard, horse.getFirstPassenger())) return null;
        double radius = GarrisonConfig.REMOUNT_RADIUS.get();
        return guard.distanceToSqr(horse) <= radius * radius ? horse : null;
    }

    private static boolean mayRemountBehind(Guard guard, net.minecraft.world.entity.Entity front) {
        if (front instanceof Guard other) {
            return HandOver.compatible(guard.getData(ModAttachments.GUARD_DUTY), other.getData(ModAttachments.GUARD_DUTY));
        }
        return front instanceof net.minecraft.server.level.ServerPlayer player && Authority.mayOrder(player, guard, Order.MOUNT);
    }

    /**
     * Also called from the duty tick, so a goal that never gets to run cannot leave a stale wish. During a fight only the
     * window counts: a guard that chased its target away from the horse may still come back in time.
     */
    static void expire(Guard guard) {
        MountLink link = Mounts.link(guard);
        if (!link.wantsMount() || link.unseatedAt() <= 0) return;
        // After a dimension change the riders are put back on: seated on its camel the guard has nothing to remount.
        if (Seats.ridesLinkedMount(guard)) {
            guard.setData(ModAttachments.MOUNT, link.withUnseatedAt(0L));
            return;
        }
        long now = guard.level().getGameTime();
        String why = null;
        if (!RemountRules.inWindow(now, link.unseatedAt(), GarrisonConfig.REMOUNT_TIMEOUT_TICKS.get())) why = "window passed";
        else if (guard.getTarget() == null && guard.getVehicle() == null && horse(guard, link) == null) why = "horse gone or out of reach";
        if (why == null) return;
        PairOrders.driverGone(guard);
        guard.setData(ModAttachments.MOUNT, link.withWants(false).withUnseatedAt(0L));
        LOGGER.debug("Guard {} gave up on remounting: {}", guard.getUUID(), why);
    }

    /** Ends the wish without touching the navigation (it may be another goal's walk). */
    private void clearWish(String why) {
        PairOrders.driverGone(guard);
        guard.setData(ModAttachments.MOUNT, Mounts.link(guard).withWants(false).withUnseatedAt(0L));
        LOGGER.debug("Guard {} gave up on remounting: {}", guard.getUUID(), why);
    }

    private void giveUp(String why) {
        clearWish(why);
        guard.getNavigation().stop();
    }
}
