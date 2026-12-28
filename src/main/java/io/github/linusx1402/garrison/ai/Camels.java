package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.GarrisonConfig;
import java.util.OptionalDouble;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.camel.Camel;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/** What a camel under a guard does differently from a horse: its Brain is stopped and its speeds are its own. */
public final class Camels {
    /** Camel modifiers that match a foot guard's duty stroll (0.5) and travel (0.6) pace, see {@link #dutyModifier}. */
    private static final double CAMEL_STROLL_MODIFIER = 0.58;
    private static final double CAMEL_TRAVEL_MODIFIER = 0.85;

    private Camels() {}

    /** A camel proper; camel husks are no mounts. False for null, the vehicle of a guard on foot. */
    public static boolean isCamel(@Nullable Entity entity) {
        return entity != null && MountKind.of(entity.getType()).orElse(null) == MountKind.CAMEL;
    }

    /**
     * A guard has taken the reins: drops what the Brain (no longer ticked, see CamelMixin) had in mind and gets the camel
     * on its feet. The hurt and panic memories go too: nothing clears them while the Brain rests, and the camel would bolt
     * when the guard gets off much later. The navigation is stopped only when the path was the Brain's, not one the rider asked for.
     */
    public static void wake(Camel camel) {
        var brain = camel.getBrain();
        boolean brainWalking = brain.hasMemoryValue(MemoryModuleType.WALK_TARGET) || brain.hasMemoryValue(MemoryModuleType.PATH);
        if (camel.level() instanceof ServerLevel level) brain.stopAll(level, camel);
        brain.eraseMemory(MemoryModuleType.HURT_BY);
        brain.eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
        brain.eraseMemory(MemoryModuleType.IS_PANICKING);
        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
        brain.eraseMemory(MemoryModuleType.PATH);
        if (brainWalking) camel.getNavigation().stop();
        if (camel.isCamelSitting() && camel.canCamelChangePose()) camel.standUp();
    }

    /**
     * The goal speed modifier of a guard that drives a camel in a spear fight or catches up: 1.0 is full travel pace, and
     * ground speed grows with the square of the modifier, so a pace {@code camelChargeFactor} times the travel pace needs its
     * square root. Empty when the guard does not drive a camel (a horse keeps 1.0).
     */
    public static OptionalDouble chargeModifier(Guard guard) {
        if (!isCamel(guard.getVehicle()) || !Mounts.ridesOwnMount(guard)) return OptionalDouble.empty();
        return OptionalDouble.of(Math.sqrt(GarrisonConfig.CAMEL_CHARGE_FACTOR.get()));
    }

    /**
     * Duty walking (stroll, travel) is asked at modifiers made for horses and guards on foot. A camel at full pace goes about
     * as fast as a guard on foot, but at the low duty modifiers a guard on foot is much faster than a camel (a camel's speed
     * grows with the square of the modifier), so a driven camel gets its own modifiers for the same ground speed (measured
     * against a foot guard at {@code horseModifier} 0.5 and 0.6). Others unchanged.
     */
    public static double dutyModifier(Guard guard, boolean stroll, double horseModifier) {
        if (!isCamel(guard.getVehicle()) || !Mounts.ridesOwnMount(guard)) return horseModifier;
        return stroll ? CAMEL_STROLL_MODIFIER : CAMEL_TRAVEL_MODIFIER;
    }
}
