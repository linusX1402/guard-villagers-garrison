package io.github.linusx1402.garrison.mixin.basemod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Why: the base mod's "friendly in the line of fire" test (used by crossbow and bow guards) blocks a shot when a guard,
 * villager, golem or the guard's owner stands in the lane. A guard seated behind another rider of its camel (or behind a
 * player) always has that rider straight ahead, so it could never shoot forward. Riders of the same vehicle are dropped
 * from the lane; everything else, and guards on foot, keeps the base behaviour.
 */
@Mixin(targets = "tallestegg.guardvillagers.common.entities.Guard$RangedCrossbowAttackPassiveGoal")
public abstract class FriendlyLaneMixin {
    @WrapOperation(method = "friendlyInLineOfSight",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private static List<Entity> garrison$ignoreSameMount(Level level, Entity self, AABB box, Operation<List<Entity>> original,
                                                         @Local(argsOnly = true) Mob mob) {
        List<Entity> found = original.call(level, self, box);
        if (!mob.isPassenger()) return found;
        Entity root = mob.getRootVehicle();
        return found.stream().filter(e -> e.getRootVehicle() != root).toList();
    }
}
