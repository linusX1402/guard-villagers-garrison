package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.rules.MountedFollowRules;
import java.util.OptionalDouble;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.camel.Camel;
import tallestegg.guardvillagers.common.entities.Guard;

/** What a camel under a guard does differently from a horse: its Brain is stopped and its speeds are its own. */
public final class Camels {
    private Camels() {}

    /** A camel proper; camel husks are no mounts. */
    public static boolean isCamel(Entity entity) {
        return MountKind.of(entity.getType()).orElse(null) == MountKind.CAMEL;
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

    /** The speed modifier of a charge, for a guard driving a camel; empty otherwise. */
    public static OptionalDouble chargeModifier(Guard guard) {
        return modifier(guard, GarrisonConfig.CAMEL_CHARGE_SPEED.get());
    }

    /**
     * The follow speed: {@code horseSpeed} (a {@link MountedFollowRules} modifier) unchanged for other mounts. A camel
     * catches up at the charge speed, follows at about foot guard speed and goes at half of that when slow.
     */
    public static double followModifier(Guard guard, double horseSpeed) {
        double travel = GarrisonConfig.GUARD_TOP_SPEED.get();
        double value = horseSpeed >= MountedFollowRules.CATCH_UP_SPEED ? GarrisonConfig.CAMEL_CHARGE_SPEED.get()
                : horseSpeed <= MountedFollowRules.SLOW_SPEED ? travel / 2 : travel;
        return modifier(guard, value).orElse(horseSpeed);
    }

    /** The navigation modifier that makes the driven camel's speed value {@code value} (ground speed grows with its square). */
    private static OptionalDouble modifier(Guard guard, double value) {
        if (!(guard.getVehicle() instanceof Camel camel) || !isCamel(camel) || !Mounts.ridesOwnMount(guard)) return OptionalDouble.empty();
        double speed = camel.getAttributeValue(Attributes.MOVEMENT_SPEED);
        return speed > 0 ? OptionalDouble.of(value / speed) : OptionalDouble.empty();
    }
}
