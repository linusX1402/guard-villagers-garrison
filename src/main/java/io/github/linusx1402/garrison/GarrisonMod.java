package io.github.linusx1402.garrison;

import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.registry.ModCreativeTabs;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModEnchantments;
import io.github.linusx1402.garrison.enchant.EnchantConfig;
import io.github.linusx1402.garrison.registry.ModItems;
import io.github.linusx1402.garrison.worldgen.BaseGuardSpawns;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

@Mod(GarrisonMod.MOD_ID)
public class GarrisonMod {
    public static final String MOD_ID = "guardvillagersgarrison";

    public GarrisonMod(IEventBus modBus, ModContainer container) {
        ModBlocks.BLOCKS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModAttachments.ATTACHMENT_TYPES.register(modBus);
        ModDataComponents.DATA_COMPONENTS.register(modBus);
        ModCreativeTabs.CREATIVE_TABS.register(modBus);
        io.github.linusx1402.garrison.registry.ModStructureProcessors.PROCESSORS.register(modBus);
        container.registerConfig(ModConfig.Type.LOCAL, GarrisonConfig.SPEC);
        ModEnchantments.register(modBus);
        container.registerConfig(ModConfig.Type.LOCAL, EnchantConfig.SPEC, "guardvillagersgarrison-enchantments.toml");
        BaseGuardSpawns.listenToBaseConfig();
    }
}
