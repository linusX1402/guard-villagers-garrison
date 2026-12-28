package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.MountKind;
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
}
