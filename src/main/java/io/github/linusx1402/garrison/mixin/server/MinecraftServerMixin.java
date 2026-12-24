package io.github.linusx1402.garrison.mixin.server;

import io.github.linusx1402.garrison.config.WorldConfigHook;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * NeoForge loads the SYNCED configs inside {@code initServer} (integrated, dedicated and GameTest server alike) and has
 * no event before that. The head of {@code runServer}, which calls {@code initServer} first, is the last point where the
 * world's copy of our config can be written so that NeoForge loads it in the same start. We only observe the call.
 */
@Mixin(MinecraftServer.class)
abstract class MinecraftServerMixin {
    @Inject(method = "runServer", at = @At("HEAD"))
    private void garrison$copyConfigIntoWorld(CallbackInfo ci) {
        WorldConfigHook.beforeServerStart((MinecraftServer) (Object) this);
    }
}
