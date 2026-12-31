package io.github.linusx1402.garrison.config;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import java.nio.file.Path;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;

/**
 * Called by {@code MinecraftServerMixin} at the head of {@code MinecraftServer.runServer}, on the server thread, before
 * {@code initServer} calls NeoForge's {@code ServerLifecycleHooks.handleServerAboutToStart}, which loads the SYNCED
 * configs. NeoForge picks {@code <world>/syncedconfig/<file>} over the global file when it exists and binds the loaded
 * config (and so every later save, e.g. from the config screen) to that file. Covers the integrated, dedicated and
 * GameTest servers, which all start through {@code runServer}.
 */
public final class WorldConfigHook {
    /** Same folder NeoForge uses ({@code ServerLifecycleHooks.SYNCEDCONFIG}). */
    public static final LevelResource SYNCED_CONFIG_DIR = new LevelResource("syncedconfig");

    private WorldConfigHook() {}

    public static Path worldFile(MinecraftServer server) {
        return server.getWorldPath(SYNCED_CONFIG_DIR).resolve(GarrisonMod.CONFIG_FILE);
    }

    public static Path globalFile() {
        return FMLPaths.CONFIGDIR.get().resolve(GarrisonMod.CONFIG_FILE);
    }

    public static void beforeServerStart(MinecraftServer server) {
        try {
            Path world = worldFile(server);
            Path worldDir = world.getParent();
            String name = worldDir != null && worldDir.getParent() != null && worldDir.getParent().getFileName() != null
                    ? worldDir.getParent().getFileName().toString() : String.valueOf(world);
            WorldConfigCopy.Outcome outcome = WorldConfigCopy.ensure(globalFile(), world, file -> WorldConfigCopy.writeSpecDefaults(GarrisonConfig.SPEC, file), name);
            ConfigMigrationFiles.moveWorldDefaults(world, outcome);
        } catch (java.io.IOException | RuntimeException e) {
            // The server must start whatever happens here; NeoForge then uses the global file.
            LogUtils.getLogger().warn("Could not prepare the world's copy of {}", GarrisonMod.CONFIG_FILE, e);
        }
    }

}
