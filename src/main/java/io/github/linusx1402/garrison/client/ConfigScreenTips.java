package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

/**
 * Client only: on the title screen the "Gameplay settings" button of our config page is greyed out (the settings are
 * saved per world). NeoForge's own tooltip only says "only available while a world is loaded"; this one says what to do.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class ConfigScreenTips {
    /** Lang key of the tooltip, and of the button it belongs to. */
    public static final String TIP_KEY = "guardvillagersgarrison.configuration.section.guardvillagersgarrison.synced.toml.tooltip";
    public static final String BUTTON_KEY = "guardvillagersgarrison.configuration.section.guardvillagersgarrison.synced.toml";

    private ConfigScreenTips() {}

    @SubscribeEvent
    static void onInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof ConfigurationScreen)) return;
        String label = Component.translatable(BUTTON_KEY).getString();
        for (var child : event.getScreen().children()) {
            if (!(child instanceof ContainerObjectSelectionList<?> list)) continue;
            for (var entry : list.children()) {
                for (var part : entry.children()) {
                    if (part instanceof AbstractWidget w && !w.active && w.getMessage().getString().startsWith(label)) {
                        w.setTooltip(Tooltip.create(Component.translatable(TIP_KEY)));
                    }
                }
            }
        }
    }
}
