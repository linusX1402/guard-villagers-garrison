package io.github.linusx1402.garrison.gametest;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.file.FileNotFoundAction;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.config.WorldConfigHook;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * M3d-S1: the world's copy of the synced config exists after the server started, NeoForge loaded our config from it
 * (so the config screen saves into it), and a value read through {@link GarrisonConfig} equals the file's value.
 * Needs no place in the world; it runs in the default test area.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ConfigCopyGameTests {
    private ConfigCopyGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "config_world_copy_loaded");
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 40, 1, true), ConfigCopyGameTests::worldCopyLoaded));
    }

    private static void worldCopyLoaded(GameTestHelper helper) {
        Path world = WorldConfigHook.worldFile(helper.getLevel().getServer());
        helper.assertTrue(Files.isRegularFile(world), "the world's copy should exist at " + world);

        ModConfig synced = ModConfigs.getModConfigs(GarrisonMod.MOD_ID).stream()
                .filter(c -> c.getType() == ModConfig.Type.SYNCED).findFirst().orElse(null);
        helper.assertTrue(synced != null, "our SYNCED config should be registered");
        Path bound = synced.getFullPath();
        LogUtils.getLogger().info("[config_world_copy_loaded] synced config bound to {} (world copy {}, global {})",
                bound, world, WorldConfigHook.globalFile());
        helper.assertTrue(bound != null && same(bound, world), "the loaded config should be bound to " + world + " but is " + bound);

        CommentedConfig file = TomlFormat.instance().createParser().parse(world, FileNotFoundAction.THROW_ERROR);
        Object inFile = file.get("guards.settlementGuardCap");
        helper.assertTrue(inFile instanceof Number, "the copy should hold guards.settlementGuardCap");
        int loaded = GarrisonConfig.SETTLEMENT_GUARD_CAP.get();
        helper.assertTrue(((Number) inFile).intValue() == loaded,
                "GarrisonConfig reads " + loaded + " but the world file holds " + inFile);
        helper.succeed();
    }

    private static boolean same(Path a, Path b) {
        try {
            return Files.isSameFile(a, b);
        } catch (IOException e) {
            return a.toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize());
        }
    }
}
