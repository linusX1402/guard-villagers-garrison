package io.github.linusx1402.garrison.client;

import java.util.Optional;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * Finds and opens the base mod's (Guard Villagers) own config screen, so our config screen can link to it on a page of
 * its own instead of mixing its options into ours. Nothing of the base mod is copied.
 */
public final class BaseModSettings {
    /** Mod id of the base mod (Guard Villagers). */
    public static final String BASE_MOD_ID = "guardvillagers";

    private BaseModSettings() {}

    /**
     * Whether the entry is shown: only when the base mod's container exists. Pure decision, so it is unit-tested.
     */
    public static boolean shouldShow(boolean baseLoaded) {
        return baseLoaded;
    }

    /** Whether the base mod is loaded (it is a required dependency, so this is true in practice). */
    public static boolean isAvailable() {
        return shouldShow(ModList.get().getModContainerById(BASE_MOD_ID).isPresent());
    }

    /**
     * The base mod's settings screen with {@code parent} as the screen to return to, or empty when the base mod is not
     * there. Prefers the base mod's own registered factory; falls back to NeoForge's generic screen.
     */
    public static Optional<Screen> create(Screen parent) {
        Optional<? extends ModContainer> container = ModList.get().getModContainerById(BASE_MOD_ID);
        if (container.isEmpty()) {
            return Optional.empty();
        }
        ModContainer base = container.get();
        Optional<IConfigScreenFactory> factory = base.getCustomExtension(IConfigScreenFactory.class);
        try {
            if (factory.isPresent()) {
                return Optional.ofNullable(factory.get().createScreen(base, parent));
            }
            return Optional.of(new ConfigurationScreen(base, parent));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
