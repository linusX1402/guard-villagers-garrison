package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import tallestegg.guardvillagers.common.entities.Guard;

/** Reads the guard's {@link MountLink} and tells whether it sits on the horse it is linked to. */
public final class Mounts {
    private Mounts() {}

    public static MountLink link(Guard guard) {
        return guard.getData(ModAttachments.MOUNT);
    }

    /**
     * "Own mount": the guard is the first passenger of an {@link AbstractHorse} whose UUID is the linked one.
     * Any other vehicle (boat, cart, a different horse) keeps the ordinary passenger rules.
     */
    public static boolean ridesOwnMount(Guard guard) {
        if (!(guard.getVehicle() instanceof AbstractHorse horse)) return false;
        var linked = link(guard).horse();
        if (linked.isEmpty() || !linked.get().equals(horse.getUUID())) return false;
        var passengers = horse.getPassengers();
        Entity first = passengers.isEmpty() ? null : passengers.getFirst();
        return first == guard;
    }
}
