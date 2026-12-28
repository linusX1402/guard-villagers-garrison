package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.command.BackSeat;
import io.github.linusx1402.garrison.command.HorseChoice;
import io.github.linusx1402.garrison.command.PairOrders;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Walks a guard to the horse of a Mount order and puts it in the saddle. The order sets a {@link Target} on the guard's
 * {@link DutyState} (transient, never saved). A guard that cannot get there in time, or whose horse stops being usable,
 * gives up silently: no message to anyone, only a debug log line (user decision).
 */
public final class MountGoal extends Goal {
    /** The horse to walk to, the game time the order was given and the ordering player (null: unknown). */
    public record Target(UUID horse, long startTick, @Nullable UUID player) {}

    private static final org.slf4j.Logger LOGGER = LogUtils.getLogger();
    private static final double MOUNT_DISTANCE = 2.0;
    private static final double WALK_SPEED = 0.75;

    private final Guard guard;

    public MountGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (RetreatState.isRetreating(guard)) return false;
        DutyState state = DutyState.of(guard);
        if (state.mountTarget() == null) return false;
        // A stale order (the guard sits on something now, or the walk ran out) must not live on: clear it here.
        if (guard.getVehicle() != null) {
            state.setMountTarget(null);
            return false;
        }
        expire(guard, state);
        return state.mountTarget() != null && guard.getTarget() == null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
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
        DutyState state = DutyState.of(guard);
        Target target = state.mountTarget();
        if (target == null) return;
        long now = guard.level().getGameTime();
        if (now - target.startTick() > GarrisonConfig.MOUNT_WALK_TIMEOUT_TICKS.get()) {
            giveUp(state, "timeout");
            return;
        }
        AbstractHorse horse = HorseChoice.find(guard, target.horse());
        // The (costly) usable check runs every 10 ticks, and again before sitting down: somebody may have got on.
        if (horse == null || !horse.isAlive() || ((guard.tickCount % 10 == 0 || guard.distanceTo(horse) <= MOUNT_DISTANCE) && exclusion(guard, horse, target) != null)) {
            giveUp(state, horse == null ? "horse gone" : "horse no longer usable");
            return;
        }
        // A mount somebody rides is steered by its rider's navigation: leave it alone.
        if (horse.getPassengers().isEmpty()) horse.getNavigation().stop();
        if (guard.distanceTo(horse) <= MOUNT_DISTANCE) {
            // Before riding: afterwards getNavigation() is the horse's, and the guard's own path would stay alive.
            guard.getNavigation().stop();
            Entity front = horse.getFirstPassenger();
            // Asked before sitting down: both answers change once the guard is on.
            boolean steering = front instanceof Guard f && Seats.steersForDriver(f);
            boolean returning = steering && Seats.expectedBack(guard, horse);
            if (guard.startRiding(horse)) {
                if (returning) {
                    // The driver of a camel its gunner steers, inside the window: exactly like a remount.
                    guard.setData(ModAttachments.MOUNT, Mounts.link(guard).withWants(true).withUnseatedAt(0L));
                    PairOrders.driverReturned(guard);
                } else {
                    boolean back = front != null && guard.getVehicle() == horse && horse.getFirstPassenger() != guard;
                    guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(horse.getUUID()), true, 0L).withGunner(back));
                    // Somebody else behind a steering gunner: the gunner drives for good, the unseated driver is not coming back to it.
                    if (steering && back) PairOrders.promote((Guard) front);
                    if (back) BackSeat.boarded(guard, front);
                }
                Mounts.ensureModifiers(guard);
                state.setMountTarget(null);
            } else if (!(horse.getFirstPassenger() instanceof Guard)) {
                // the base mod adds its speed before it knows whether the guard gets on
                Mounts.removeModifiers(horse);
            }
            // a failed mount, e.g. the boarding cooldown right after an unseat, is retried until the window/timeout ends
            return;
        }
        guard.getLookControl().setLookAt(horse);
        if (guard.getNavigation().isDone() || guard.tickCount % 10 == 0) {
            guard.getNavigation().moveTo(horse, WALK_SPEED);
        }
    }

    /** Also called from the duty tick: a timeout or a lost horse ends the order even if this goal never runs. */
    static void expire(Guard guard, DutyState state) {
        Target target = state.mountTarget();
        if (target == null) return;
        String why = null;
        if (guard.level().getGameTime() - target.startTick() > GarrisonConfig.MOUNT_WALK_TIMEOUT_TICKS.get()) why = "timeout";
        else {
            AbstractHorse horse = HorseChoice.find(guard, target.horse());
            if (horse == null) why = "horse gone";
            else if (exclusion(guard, horse, target) != null) why = "horse no longer usable";
        }
        if (why == null) return;
        state.setMountTarget(null);
        PairOrders.driverGone(guard);
        guard.setData(ModAttachments.MOUNT, Mounts.link(guard).withWants(false));
        LOGGER.debug("Guard {} gave up on mounting: {}", guard.getUUID(), why);
    }

    /** The usable check for the walk: the ordering player (if online) may hold the leash and is the one ownership is checked for. */
    private static HorseChoice.@Nullable Exclusion exclusion(Guard guard, AbstractHorse horse, Target target) {
        ServerPlayer player = target.player() != null && guard.level().getPlayerByUUID(target.player()) instanceof ServerPlayer sp ? sp : null;
        return HorseChoice.exclusion(guard, horse, player);
    }

    private void giveUp(DutyState state, String why) {
        state.setMountTarget(null);
        PairOrders.driverGone(guard);
        guard.setData(ModAttachments.MOUNT, Mounts.link(guard).withWants(false));
        guard.getNavigation().stop();
        LOGGER.debug("Guard {} gave up on mounting: {}", guard.getUUID(), why);
    }

    /** For the order: where {@code horse} is wanted. */
    public static @Nullable Target target(Guard guard) {
        return DutyState.of(guard).mountTarget();
    }
}
