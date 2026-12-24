package io.github.linusx1402.garrison.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.slf4j.Logger;

/**
 * Gives a world its own copy of the global synced config, so the world keeps its gameplay values when the global file
 * changes later. Pure file logic, tested with temp dirs; {@code WorldConfigHook} calls it before NeoForge loads the
 * SYNCED configs, so NeoForge then finds the copy as the world's override and binds the loaded config to it.
 *
 * <p>Rules: a world file that exists is never touched. A missing world file is copied byte for byte from the global
 * file. When the global file does not exist yet (first start of a new instance), the spec defaults are written to the
 * global file first, so the global file is there as the template for later worlds, and then copied. Any IO failure
 * logs a warning, removes a half-written world file and leaves NeoForge to use the global file, as before.
 */
public final class WorldConfigCopy {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Writes the spec defaults into a file. */
    @FunctionalInterface
    public interface DefaultsWriter {
        void write(Path file) throws IOException;
    }

    public enum Outcome {
        /** The world had no copy and got one now. */
        COPIED,
        /** The world already has its own file; nothing was written. */
        ALREADY_THERE,
        /** The copy could not be made; the world uses the global file this start. */
        FAILED
    }

    private WorldConfigCopy() {}

    /** Same content NeoForge writes for a missing file: the spec corrected into an empty config, as TOML. */
    public static void writeSpecDefaults(ModConfigSpec spec, Path file) {
        CommentedConfig config = TomlFormat.newConfig(LinkedHashMap::new);
        spec.correct(config);
        TomlFormat.instance().createWriter().write(config, file, WritingMode.REPLACE);
    }

    /**
     * @param globalFile the global synced config, e.g. {@code config/guardvillagersgarrison-synced.toml}
     * @param worldFile the world's copy, e.g. {@code <world>/syncedconfig/guardvillagersgarrison-synced.toml}
     * @param defaults writes the spec defaults when the global file does not exist yet
     * @param worldName for the log line
     */
    public static Outcome ensure(Path globalFile, Path worldFile, DefaultsWriter defaults, String worldName) {
        if (Files.exists(worldFile)) return Outcome.ALREADY_THERE;
        try {
            if (!Files.exists(globalFile)) {
                Path parent = globalFile.getParent();
                if (parent != null) Files.createDirectories(parent);
                defaults.write(globalFile);
                LOGGER.info("Wrote the default config to {} as the template for new worlds", globalFile);
            }
            Path parent = worldFile.getParent();
            if (parent != null) Files.createDirectories(parent);
            // Without REPLACE_EXISTING: never overwrites a file that appeared in the meantime.
            try {
                Files.copy(globalFile, worldFile);
            } catch (FileAlreadyExistsException e) {
                return Outcome.ALREADY_THERE;
            }
            LOGGER.info("Copied the global config into world {} ({})", worldName, worldFile);
            return Outcome.COPIED;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not copy the global config {} into world {}; the world uses the global file this start",
                    globalFile, worldName, e);
            try {
                Files.deleteIfExists(worldFile);
            } catch (IOException | RuntimeException ignored) {
                // Nothing more to do; NeoForge corrects or recreates a broken file when it loads it.
            }
            return Outcome.FAILED;
        }
    }
}
