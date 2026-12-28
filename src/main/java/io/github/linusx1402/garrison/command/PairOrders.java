package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.HandOver;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The two guards of a camel act as one: the driver holds the duty, the gunner sits behind. This is the only place that
 * moves a duty from one of them to the other, for a swap, a driver that dies or is ordered off, and a remount window that
 * ran out. Everything goes through {@link GuardDuties} (so the roster follows), never two holders of one post, never none.
 */
public final class PairOrders {
    private PairOrders() {}

    /**
     * {@code to} takes the duty, the follow state and the roster entry of {@code from}; {@code from} keeps none. Stops the
     * mount's path, so a leg the old driver sent it on does not run on. {@code from} may be dead or on foot.
     */
    public static void handOver(Guard from, Guard to) {
        GuardDuty fromDuty = from.getData(ModAttachments.GUARD_DUTY);
        GuardDuty toDuty = to.getData(ModAttachments.GUARD_DUTY);
        boolean following = from.isFollowing();
        boolean patrolling = from.isPatrolling();
        // The giver first: while one write is half done the post has no holder rather than two.
        from.setFollowing(false);
        from.setPatrolling(false);
        GuardDuties.set(from, HandOver.cleared(fromDuty));
        // Only for guards that may share a camel (same owner and settlement); else the receiver stays where it is.
        boolean fits = HandOver.passes(fromDuty, toDuty, leaderMayCommand(fromDuty, to));
        to.setFollowing(fits && following);
        to.setPatrolling(fits && patrolling);
        GuardDuties.set(to, fits ? HandOver.received(fromDuty, toDuty)
                : HandOver.staying(toDuty, net.minecraft.core.GlobalPos.of(to.level().dimension(), to.blockPosition())));
        DutyState.of(from).orderGiven();
        DutyState.of(to).orderGiven();
        stopMount(from);
        stopMount(to);
        Mounts.ensureModifiers(to);
    }

    /** Whether the player the giver follows is online and may command the receiver (true when it follows nobody). */
    private static boolean leaderMayCommand(GuardDuty from, Guard to) {
        if (from.leader().isEmpty()) return true;
        var server = to.level().getServer();
        var player = server == null ? null : server.getPlayerList().getPlayer(from.leader().get());
        return player != null && Authority.allowed(player, to) != 0;
    }

    /**
     * Exchanges the two seats of the camel the guard sits on, the gunner flags and the duty: the guard behind takes the
     * front seat, the link role and the duty of the one in front. False, and nothing changes, unless exactly two guards sit
     * on their own camel.
     */
    public static boolean swap(Guard guard) {
        Optional<Guard> partner = Seats.partner(guard);
        if (partner.isEmpty() || guard.getVehicle().getPassengers().size() != 2) return false;
        Entity mount = guard.getVehicle();
        Guard driver = Seats.driver(mount).orElse(null);
        Guard gunner = Seats.gunner(mount).orElse(null);
        if (driver == null || gunner == null || !Seats.swap(mount)) return false;
        setGunner(driver, true);
        setGunner(gunner, false);
        handOver(driver, gunner);
        return true;
    }

    /**
     * The driver is gone (dead, ordered off, window over): the gunner takes the front seat, the driver's link role and its
     * duty. Nothing happens when the driver has no guard on its camel.
     */
    public static boolean succeed(Guard driver, Guard gunner) {
        Seats.moveToFront(gunner);
        MountLink link = Mounts.link(gunner);
        gunner.setData(ModAttachments.MOUNT, link.withGunner(false).withWants(true).withUnseatedAt(0L));
        handOver(driver, gunner);
        return true;
    }

    /** The guard on the back seat of the camel this guard sits on, if any, takes over for it. */
    public static void driverLeaves(Guard driver) {
        if (Seats.isGunner(driver)) return;
        Seats.partner(driver).ifPresent(gunner -> succeed(driver, gunner));
    }

    /**
     * A driver died or could not come back inside its remount window. The gunner that has been steering since the unseat
     * keeps the camel for good, with the duty. Looks only at a loaded camel, never loads a chunk.
     */
    public static void driverGone(Guard driver) {
        steeringFor(driver).ifPresent(gunner -> succeed(driver, gunner));
    }

    /** The gunner steering the camel linked to this driver, if the driver is not on it. */
    public static Optional<Guard> steeringFor(Guard driver) {
        if (driver.getVehicle() != null && Seats.ridesLinkedMount(driver)) return Optional.empty();
        var link = Mounts.link(driver).horse();
        if (link.isEmpty() || !(driver.level() instanceof ServerLevel level)) return Optional.empty();
        if (!(level.getEntity(link.get()) instanceof AbstractHorse mount) || !(mount.getFirstPassenger() instanceof Guard front)) return Optional.empty();
        return front != driver && Seats.steersForDriver(front) ? Optional.of(front) : Optional.empty();
    }

    /** A gunner in front that nobody is expected back for drives for good: no flag, no duty of its own. */
    public static void promote(Guard gunner) {
        gunner.setData(ModAttachments.MOUNT, Mounts.link(gunner).withGunner(false).withWants(true).withUnseatedAt(0L));
        Mounts.ensureModifiers(gunner);
        Rosters.update(gunner);
    }

    /** A driver back from its unseat inside the window takes the front seat; its gunner, the one steering, goes behind. */
    public static void driverReturned(Guard driver) {
        Seats.moveToFront(driver);
        for (Entity passenger : driver.getVehicle().getPassengers()) {
            if (passenger instanceof Guard other && other != driver && Seats.ridesLinkedMount(other)) {
                setGunner(other, true);
                // It held the reins for the driver and has no duty: nothing to give back.
                other.getNavigation().stop();
            }
        }
        stopMount(driver);
        Mounts.ensureModifiers(driver);
        Rosters.update(driver);
    }

    private static void setGunner(Guard guard, boolean gunner) {
        guard.setData(ModAttachments.MOUNT, Mounts.link(guard).withGunner(gunner));
    }

    private static void stopMount(Guard guard) {
        guard.getNavigation().stop();
        if (guard.getVehicle() != null) guard.getVehicle().getPassengers().forEach(p -> {
            if (p instanceof net.minecraft.world.entity.Mob mob) mob.getNavigation().stop();
        });
        if (guard.getVehicle() instanceof net.minecraft.world.entity.Mob mob) mob.getNavigation().stop();
    }
}
