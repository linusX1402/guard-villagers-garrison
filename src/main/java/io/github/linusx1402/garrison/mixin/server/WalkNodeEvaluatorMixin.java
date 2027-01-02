package io.github.linusx1402.garrison.mixin.server;

import io.github.linusx1402.garrison.ai.NodeEvaluatorAccess;
import io.github.linusx1402.garrison.ai.PortalAvoid;
import io.github.linusx1402.garrison.ai.WaterAvoid;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A horse that carries a guard keeps out of nether portals like the guard does (see {@link PortalAvoid}). */
@Mixin(WalkNodeEvaluator.class)
public abstract class WalkNodeEvaluatorMixin {
    @Inject(method = "getNeighbors", at = @At("RETURN"), cancellable = true, require = 1)
    private void guardvillagersgarrison$aroundPortals(Node[] neighbors, Node node, CallbackInfoReturnable<Integer> cir) {
        NodeEvaluatorAccess self = (NodeEvaluatorAccess) this;
        if (WaterAvoid.applies(self.guardvillagersgarrison$mob())) {
            WaterAvoid.raise(neighbors, cir.getReturnValue(), self.guardvillagersgarrison$context());
        }
        if (!PortalAvoid.appliesToMount(self.guardvillagersgarrison$mob())) return;
        var context = self.guardvillagersgarrison$context();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        cir.setReturnValue(PortalAvoid.filter(neighbors, cir.getReturnValue(), node,
                (x, y, z) -> PortalAvoid.isPortal(context.getBlockState(pos.set(x, y, z))), self.guardvillagersgarrison$height(), self.guardvillagersgarrison$width()));
    }
}
