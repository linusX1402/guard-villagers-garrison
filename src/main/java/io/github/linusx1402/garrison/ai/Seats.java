package io.github.linusx1402.garrison.ai;

import com.google.common.collect.ImmutableList;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.mixin.server.EntityPassengersAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Who sits where on a mount, and the only place that knows about pairs. The first passenger is in front and steers, the
 * second sits behind. Nothing here changes a guard's {@code MountLink} or duties.
 */
public final class Seats {
    private Seats() {}

    /** The guard in the front seat. */
    public static Optional<Guard> driver(Entity mount) {
        return guardAt(mount, 0);
    }

    /** The guard in the back seat. */
    public static Optional<Guard> gunner(Entity mount) {
        return guardAt(mount, 1);
    }

    /** Whether the guard sits on its linked mount, in either seat. */
    public static boolean ridesLinkedMount(Guard guard) {
        if (!(guard.getVehicle() instanceof AbstractHorse mount)) return false;
        var linked = Mounts.link(guard).horse();
        return linked.isPresent() && linked.get().equals(mount.getUUID());
    }

    /**
     * A Mount order stands and the guard is not on its mount yet: it walks to the mount, or it is in its remount window
     * on foot. The Dismount order ends both. The card shows "Cancel mounting" for it.
     */
    public static boolean mountOrdered(Guard guard) {
        if (ridesLinkedMount(guard)) return false;
        MountLink link = Mounts.link(guard);
        return DutyState.of(guard).mountTarget() != null || link.wantsMount() && link.unseatedAt() > 0;
    }

    /** Whether the guard rides its linked mount without being in front, whoever is in front of it. */
    public static boolean isGunner(Guard guard) {
        return ridesLinkedMount(guard) && guard.getVehicle().getFirstPassenger() != guard;
    }

    /**
     * A guard meant for the back seat that sits in front because its driver was unseated: it only steers and holds the
     * seat until the driver is back or the remount window is over (see PairOrders).
     */
    public static boolean steersForDriver(Guard guard) {
        return ridesLinkedMount(guard) && guard.getVehicle().getFirstPassenger() == guard && Mounts.link(guard).gunner();
    }

    /**
     * THE rule for a driver that is expected back (the one place that defines it): a loaded, living guard linked to this
     * mount, not seated on it, meant for the front (gunner flag off), that still wants it and has an open unseat window.
     */
    public static boolean expectedBack(Guard guard, Entity mount) {
        if (!guard.isAlive() || guard.isRemoved() || guard.getVehicle() == mount) return false;
        MountLink link = Mounts.link(guard);
        return !link.gunner() && link.wantsMount() && link.unseatedAt() > 0 && link.horse().filter(mount.getUUID()::equals).isPresent();
    }

    /** The guard expected back to this mount, if one is loaded near it (see {@link #expectedBack}). */
    public static Optional<Guard> absentDriver(Entity mount) {
        double radius = Math.max(64.0, 2.0 * GarrisonConfig.MOUNT_SEARCH_RADIUS.get());
        for (Guard other : mount.level().getEntitiesOfClass(Guard.class, mount.getBoundingBox().inflate(radius))) {
            if (expectedBack(other, mount)) return Optional.of(other);
        }
        return Optional.empty();
    }

    /**
     * The gunner steering the camel of this driver while the driver is on foot inside its remount window, if it is loaded.
     * Only a driver that is expected back counts: an old link (dismounted, window missed) is no driver of that camel.
     */
    public static Optional<Guard> steeringFor(Guard driver) {
        if (driver.getVehicle() != null && ridesLinkedMount(driver)) return Optional.empty();
        MountLink own = Mounts.link(driver);
        if (own.gunner() || !own.wantsMount() || own.unseatedAt() <= 0) return Optional.empty();
        var link = own.horse();
        if (link.isEmpty() || !(driver.level() instanceof ServerLevel level)) return Optional.empty();
        if (!(level.getEntity(link.get()) instanceof AbstractHorse mount) || !(mount.getFirstPassenger() instanceof Guard front)) return Optional.empty();
        return front != driver && steersForDriver(front) ? Optional.of(front) : Optional.empty();
    }

    /**
     * The other guard of the pair: the one sharing the mount; in the remount window the driver that is expected back for the
     * steering gunner, and that gunner for the driver. THE helper for everything that must reach both guards.
     */
    public static Optional<Guard> pairOf(Guard guard) {
        Optional<Guard> partner = partner(guard);
        if (partner.isPresent()) return partner;
        if (steersForDriver(guard)) return absentDriver(guard.getVehicle());
        return steeringFor(guard);
    }

    /** The other guard on the same mount, if both ride it as their linked mount. */
    public static Optional<Guard> partner(Guard guard) {
        if (!ridesLinkedMount(guard)) return Optional.empty();
        for (Entity passenger : guard.getVehicle().getPassengers()) {
            if (passenger != guard && passenger instanceof Guard other && ridesLinkedMount(other)) return Optional.of(other);
        }
        return Optional.empty();
    }

    /**
     * The guard that takes the orders of this one's mount: the guard in front. The guard itself on foot, when alone, or
     * behind a player. A gunner steering during the driver's remount window passes it on to that driver, when loaded.
     */
    public static Guard driverOf(Guard guard) {
        if (!ridesLinkedMount(guard)) return guard;
        if (steersForDriver(guard)) return absentDriver(guard.getVehicle()).orElse(guard);
        return driver(guard.getVehicle()).filter(Seats::ridesLinkedMount).orElse(guard);
    }

    /** Puts a seated passenger in the front seat; the others keep their order. No effect for an entity on foot. */
    public static void moveToFront(Entity passenger) {
        Entity mount = passenger.getVehicle();
        if (mount == null || mount.getFirstPassenger() == passenger) return;
        List<Entity> order = new ArrayList<>(mount.getPassengers());
        order.remove(passenger);
        order.addFirst(passenger);
        reorder(mount, order);
    }

    /** Exchanges the two seats. False, and nothing changes, unless exactly two sit on the mount. */
    public static boolean swap(Entity mount) {
        List<Entity> passengers = mount.getPassengers();
        if (passengers.size() != 2) return false;
        reorder(mount, List.of(passengers.get(1), passengers.get(0)));
        return true;
    }

    private static Optional<Guard> guardAt(Entity mount, int seat) {
        List<Entity> passengers = mount.getPassengers();
        return passengers.size() > seat && passengers.get(seat) instanceof Guard guard ? Optional.of(guard) : Optional.empty();
    }

    /**
     * Replaces the passenger list; nobody gets off. ServerEntity compares it with the last one it sent, order included,
     * and sends the change to the clients by itself.
     */
    private static void reorder(Entity mount, List<Entity> order) {
        ((EntityPassengersAccessor) mount).garrison$setPassengers(ImmutableList.copyOf(order));
    }
}
