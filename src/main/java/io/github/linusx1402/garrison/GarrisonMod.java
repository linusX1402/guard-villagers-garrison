package io.github.linusx1402.garrison;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.config.ConfigMigration;
import io.github.linusx1402.garrison.config.ConfigMigrationFiles;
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
import net.neoforged.fml.loading.FMLPaths;

@Mod(GarrisonMod.MOD_ID)
public class GarrisonMod {
    public static final String MOD_ID = "guardvillagersgarrison";
    /** The gameplay config: each world uses {@code <world>/syncedconfig/<this>}, copied from {@code config/<this>} at its first start ({@code WorldConfigHook}). */
    public static final String CONFIG_FILE = "guardvillagersgarrison-synced.toml";
    /** The LOCAL config file of versions before the SYNCED move; migrated once, then renamed to {@code .migrated}. */
    public static final String OLD_CONFIG_FILE = "guardvillagersgarrison-local.toml";

    public GarrisonMod(IEventBus modBus, ModContainer container) {
        ModBlocks.BLOCKS.register(modBus);
        ModItems.ITEMS.register(modBus);
        ModAttachments.ATTACHMENT_TYPES.register(modBus);
        ModDataComponents.DATA_COMPONENTS.register(modBus);
        ModCreativeTabs.CREATIVE_TABS.register(modBus);
        io.github.linusx1402.garrison.registry.ModMenus.MENUS.register(modBus);
        io.github.linusx1402.garrison.registry.ModStructureProcessors.PROCESSORS.register(modBus);
        migrateOldConfig();
        container.registerConfig(ModConfig.Type.SYNCED, GarrisonConfig.SPEC, CONFIG_FILE);
        ModEnchantments.register(modBus);
        container.registerConfig(ModConfig.Type.LOCAL, EnchantConfig.SPEC, "guardvillagersgarrison-enchantments.toml");
        BaseGuardSpawns.listenToBaseConfig();
        modBus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent e) ->
                e.enqueueWork(io.github.linusx1402.garrison.settlement.SettlementNaming::listenForWaystoneNames));
    }

    private static void migrateOldConfig() {
        try {
            ConfigMigrationFiles.migrate(FMLPaths.CONFIGDIR.get(), OLD_CONFIG_FILE, CONFIG_FILE,
                    ConfigMigration.entriesOf(GarrisonConfig.SPEC));
        } catch (Exception e) {
            LogUtils.getLogger().warn("Could not move the old config {} into {}; the new config starts with defaults",
                    OLD_CONFIG_FILE, CONFIG_FILE, e);
        }
        try {
            ConfigMigrationFiles.moveOldDefaults(FMLPaths.CONFIGDIR.get(), CONFIG_FILE);
        } catch (Exception e) {
            LogUtils.getLogger().warn("Could not move the old default values of {} to the new ones", CONFIG_FILE, e);
        }
    }
}
