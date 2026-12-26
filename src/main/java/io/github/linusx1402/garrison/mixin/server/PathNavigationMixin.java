package io.github.linusx1402.garrison.mixin.server;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.linusx1402.garrison.ai.MountedPath;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A horse that carries a guard and is boxed in under a low ceiling first rides out to the nearest spot with room for the
 * rider, wherever it was sent (see {@link MountedPath}).
 */
@Mixin(PathNavigation.class)
public abstract class PathNavigationMixin {
    @WrapOperation(method = "createPath(Ljava/util/Set;IZIF)Lnet/minecraft/world/level/pathfinder/Path;", require = 1,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/pathfinder/PathFinder;findPath(Lnet/minecraft/world/level/PathNavigationRegion;Lnet/minecraft/world/entity/Mob;Ljava/util/Set;FIF)Lnet/minecraft/world/level/pathfinder/Path;"))
    private @Nullable Path guardvillagersgarrison$rideOutFirst(PathFinder finder, PathNavigationRegion region, Mob mob, Set<BlockPos> targets,
            float range, int reach, float nodesMultiplier, Operation<Path> original) {
        return MountedPath.search(mob, () -> original.call(finder, region, mob, targets, range, reach, nodesMultiplier),
                exits -> original.call(finder, region, mob, exits, range, 0, nodesMultiplier));
    }
}
