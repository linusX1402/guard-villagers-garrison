package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.command.Gates;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tallestegg.guardvillagers.networking.GuardSetPatrolPosPacket;

/** Why: the base handler lets any player set any guard's patrol position by entity ID (main thread, as for follow). */
@Mixin(GuardSetPatrolPosPacket.class)
public abstract class GuardSetPatrolPosPacketMixin {
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private static void garrison$gate(GuardSetPatrolPosPacket packet, IPayloadContext context, CallbackInfo ci) {
        if (!Gates.patrolPacket(packet, context)) ci.cancel();
    }
}
