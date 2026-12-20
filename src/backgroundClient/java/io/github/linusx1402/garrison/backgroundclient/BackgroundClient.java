package io.github.linusx1402.garrison.backgroundclient;

import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.sounds.SoundSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Dev only: lets the client run unattended behind the user's work. The options land in the run's own game directory. */
@Mod(value = "garrison_background_client", dist = Dist.CLIENT)
public final class BackgroundClient {
    public BackgroundClient(IEventBus modBus) {
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
            Options options = Minecraft.getInstance().options;
            options.pauseOnLostFocus = false;
            options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
            options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0);
            options.onboardAccessibility = false;
        }));
    }
}
