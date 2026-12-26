package io.github.linusx1402.garrison.ai;

import com.google.common.collect.ImmutableList;
import io.github.linusx1402.garrison.mixin.server.EntityPassengersAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
     * behind a player. A gunner steering during the driver's remount window is in front and so counts as itself.
     */
    public static Guard driverOf(Guard guard) {
        if (!ridesLinkedMount(guard)) return guard;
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
