package io.github.linusx1402.garrison.ai;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * What a click or the crosshair means for a mount with guards, shared by the server's click handling and the client's aim.
 * A horse with a guard on it counts as that guard. A camel keeps its own interaction (get on, inventory, feeding): it counts
 * as its driver only with the Garrison Orders in hand.
 */
public final class MountClicks {
    private MountClicks() {}

    /**
     * The guard a click on {@code entity} means: the guard itself, the guard riding a horse, or the driver of a camel when
     * {@code scrollInHand}; else null (a camel clicked without the scroll is just a camel).
     */
    public static @Nullable Guard guardClicked(@Nullable Entity entity, boolean scrollInHand) {
        if (entity instanceof Camel && !scrollInHand) return null;
        return Mounts.guardBehind(entity);
    }

    /** True for a camel that carries at least one guard: the click is vanilla's, with the right to command every guard checked first. */
    public static boolean isGuardedCamel(@Nullable Entity entity) {
        if (!(entity instanceof Camel camel)) return false;
        for (Entity passenger : camel.getPassengers()) {
            if (passenger instanceof Guard) return true;
        }
        return false;
    }

    /** Everything that lights up with a guard: its mount (if it sits on one) and every guard on that mount; else only the guard. */
    public static List<Entity> highlightSet(Guard guard) {
        Entity vehicle = guard.getVehicle();
        if (!(vehicle instanceof AbstractHorse mount)) return List.of(guard);
        return List.copyOf(together(guard, mount, mount.getPassengers().stream().filter(Guard.class::isInstance).map(e -> (Entity) e).toList()));
    }

    /** The mount first, then the guard and the other riders, without doubles. Separate from the entity types so it can be tested. */
    static <T> Set<T> together(T guard, @Nullable T mount, List<T> riders) {
        Set<T> all = new LinkedHashSet<>();
        if (mount != null) all.add(mount);
        all.add(guard);
        all.addAll(riders);
        return all;
    }
}
