package io.github.linusx1402.garrison.mixin.server;

import io.github.linusx1402.garrison.ai.MountedPath;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A horse carrying a guard is steered by whatever goal the guard runs (duty, follow, stroll, chase, the way back to the
 * village), and vanilla plans for the horse's height only. Here every search counts the rider, so paths lead around low ceilings.
 */
@Mixin(NodeEvaluator.class)
public abstract class NodeEvaluatorMixin implements io.github.linusx1402.garrison.ai.NodeEvaluatorAccess {
    @Shadow protected Mob mob;
    @Shadow protected net.minecraft.world.level.pathfinder.PathfindingContext currentContext;
    @Shadow protected int entityHeight;
    @Shadow protected int entityWidth;

    @Override public Mob guardvillagersgarrison$mob() { return mob; }
    @Override public net.minecraft.world.level.pathfinder.PathfindingContext guardvillagersgarrison$context() { return currentContext; }
    @Override public int guardvillagersgarrison$height() { return entityHeight; }
    @Override public int guardvillagersgarrison$width() { return entityWidth; }

    @Inject(method = "prepare", at = @At("TAIL"), require = 1)
    private void guardvillagersgarrison$countTheRider(PathNavigationRegion region, Mob mob, CallbackInfo ci) {
        entityHeight = MountedPath.searchHeight(mob, entityHeight);
    }
}
