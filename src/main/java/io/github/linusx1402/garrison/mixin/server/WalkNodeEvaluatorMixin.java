package io.github.linusx1402.garrison.mixin.server;

import io.github.linusx1402.garrison.ai.PortalAvoid;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A horse that carries a guard keeps out of nether portals like the guard does (see {@link PortalAvoid}). */
@Mixin(WalkNodeEvaluator.class)
public abstract class WalkNodeEvaluatorMixin {
    @Shadow protected Mob mob;
    @Shadow protected PathfindingContext currentContext;
    @Shadow protected int entityHeight;

    @Inject(method = "getNeighbors", at = @At("RETURN"), require = 1)
    private void guardvillagersgarrison$aroundPortals(Node[] neighbors, Node node, CallbackInfoReturnable<Integer> cir) {
        if (!PortalAvoid.appliesToMount(mob)) return;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        cir.setReturnValue(PortalAvoid.filter(neighbors, cir.getReturnValue(), node,
                (x, y, z) -> PortalAvoid.isPortal(currentContext.getBlockState(pos.set(x, y, z))), entityHeight));
    }
}
