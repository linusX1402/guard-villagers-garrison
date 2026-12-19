package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.command.Gates;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tallestegg.guardvillagers.networking.GuardFollowPacket;

/**
 * Why: the base handler lets any player toggle any guard's following by entity ID. NeoForge runs it on the main
 * thread: GuardNetworking registers it without executesOn, and the default handler thread is MAIN.
 */
@Mixin(GuardFollowPacket.class)
public abstract class GuardFollowPacketMixin {
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true)
    private static void garrison$gate(GuardFollowPacket packet, IPayloadContext context, CallbackInfo ci) {
        if (!Gates.followPacket(packet, context)) ci.cancel();
    }
}
