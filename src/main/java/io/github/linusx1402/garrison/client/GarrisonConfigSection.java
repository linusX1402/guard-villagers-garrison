package io.github.linusx1402.garrison.client;

import java.util.Collection;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

/**
 * Our top config page. It lists our own values as NeoForge does, plus one separate entry at the end that opens the base
 * mod's settings on a page of their own. Nothing of the base mod is merged into our sections.
 */
public final class GarrisonConfigSection extends ConfigurationScreen.ConfigurationSectionScreen {
    public static final String LABEL_KEY = "guardvillagersgarrison.configuration.base.label";
    public static final String BUTTON_KEY = "guardvillagersgarrison.configuration.base.button";
    public static final String NOTE_KEY = "guardvillagersgarrison.configuration.base.note";

    private final ModConfig.Type type;

    public GarrisonConfigSection(Screen parent, ModConfig.Type type, ModConfig modConfig, Component title) {
        super(parent, type, modConfig, title);
        this.type = type;
    }

    @Override
    protected Collection<? extends Element> createSyntheticValues() {
        if (type == ModConfig.Type.CLIENT || !BaseModSettings.isAvailable()) {
            return List.of();
        }
        Component note = Component.translatable(NOTE_KEY);
        Button open = Button.builder(Component.translatable(BUTTON_KEY),
                        b -> BaseModSettings.create(this).ifPresent(s -> Minecraft.getInstance().gui.setScreen(s)))
                .tooltip(Tooltip.create(note))
                .build();
        return List.of(new Element(Component.translatable(LABEL_KEY), note, open));
    }
}
