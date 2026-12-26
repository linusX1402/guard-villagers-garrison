package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/** Reads the guard's {@link MountLink} and tells whether it sits on the horse it is linked to. */
public final class Mounts {
    /**
     * The base mod's own compensator (a private constant there, so it is rebuilt: same id, amount and operation).
     * Source: tallestegg.guardvillagers.common.entities.Guard, private static HORSE_SPEED_COMPENSATOR
     * (id guardvillagers:horse_speed_compensator, 1.5, ADD_MULTIPLIED_TOTAL). Recheck on base-mod updates.
     */
    public static final Identifier COMPENSATOR_ID = Identifier.fromNamespaceAndPath("guardvillagers", "horse_speed_compensator");
    public static final Identifier SPEED_ID = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "mounted_speed");
    private static final double COMPENSATOR_AMOUNT = 1.5;

    private Mounts() {}

    public static MountLink link(Guard guard) {
        return guard.getData(ModAttachments.MOUNT);
    }

    /**
     * The guard a click on {@code entity} means: the guard itself, or the one riding it when it is a horse whose first
     * passenger is a guard; else null. Shared by the client's aim and the server's click handling.
     */
    public static @Nullable Guard guardBehind(@Nullable Entity entity) {
        if (entity instanceof Guard guard) return guard;
        return entity instanceof AbstractHorse horse && horse.getFirstPassenger() instanceof Guard rider ? rider : null;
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

    /**
     * Gives the horse of a guard that rides its own mount both speed modifiers (transient). The base mod adds its
     * compensator in startRiding (also on load); our own modifier is transient and missing after a reload: this runs on
     * every join and periodically, and refreshes a stale configured amount.
     * Idempotent.
     */
    public static void ensureModifiers(Guard guard) {
        if (!ridesOwnMount(guard)) return;
        AttributeInstance speed = ((AbstractHorse) guard.getVehicle()).getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        if (speed.getModifier(COMPENSATOR_ID) == null) {
            speed.addTransientModifier(new AttributeModifier(COMPENSATOR_ID, COMPENSATOR_AMOUNT, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        // Donkeys and mules take the horse bonus.
        double bonus = (Camels.isCamel(guard.getVehicle()) ? GarrisonConfig.CAMEL_SPEED_BONUS : GarrisonConfig.MOUNTED_SPEED_BONUS).get();
        AttributeModifier ours = speed.getModifier(SPEED_ID);
        if (ours == null || ours.amount() != bonus) {
            speed.addOrUpdateTransientModifier(new AttributeModifier(SPEED_ID, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** Removes both modifiers; safe when absent. */
    public static void removeModifiers(AbstractHorse horse) {
        AttributeInstance speed = horse.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(COMPENSATOR_ID);
        speed.removeModifier(SPEED_ID);
    }
}
