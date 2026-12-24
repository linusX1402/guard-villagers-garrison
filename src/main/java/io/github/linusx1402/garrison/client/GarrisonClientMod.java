package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.GarrisonMod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * Client-only entry: gives the mod a Config button in the Mods list, using NeoForge's built-in config screen. The
 * screen lists every value of {@link io.github.linusx1402.garrison.GarrisonConfig} with its translated name, comment
 * and range, plus a separate entry that opens the base mod's settings ({@link GarrisonConfigSection}). The personal
 * display settings ({@link GarrisonClientConfig}, a CLIENT config) have a page of their own. The SYNCED config can be
 * edited in singleplayer (not while open to LAN, not on a remote server).
 */
@Mod(value = GarrisonMod.MOD_ID, dist = Dist.CLIENT)
public final class GarrisonClientMod {
    public GarrisonClientMod(ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, GarrisonClientConfig.SPEC, GarrisonClientConfig.FILE);
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (mod, parent) -> new ConfigurationScreen(mod, parent, GarrisonConfigSection::new));
    }
}
