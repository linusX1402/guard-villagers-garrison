package io.github.linusx1402.garrison.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.file.FileNotFoundAction;
import com.electronwill.nightconfig.core.io.WritingMode;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;

/**
 * The one-time move of the old LOCAL config file into the SYNCED config file, both in the instance's {@code config}
 * folder. Runs when the mod is constructed, before NeoForge opens the SYNCED file at server start, so the values are
 * in place for that first load (NeoForge then adds every missing value with its comment).
 *
 * <p>Done marker: the old file is renamed to {@code <name>.migrated}. Without an old file nothing happens, so the
 * migration runs exactly once.
 */
public final class ConfigMigrationFiles {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String MIGRATED_SUFFIX = ".migrated";

    /** Marker next to the config file, written once the changed defaults were handled; it makes the move happen once. */
    public static final String DEFAULTS_MARKER_SUFFIX = ".defaults-v1";

    private ConfigMigrationFiles() {}

    /**
     * Moves values that still hold an old default to the new default (see {@link ConfigMigration#movedDefaults}),
     * exactly once per config file: afterwards a marker file {@code <name>.defaults-v1} stays, so a value the player sets
     * later is never changed again. A config file that does not exist yet gets only the marker (it starts with the new
     * defaults). Returns what was set.
     */
    public static Map<String, Object> moveOldDefaults(Path configDir, String name) throws IOException {
        Path marker = configDir.resolve(name + DEFAULTS_MARKER_SUFFIX);
        if (Files.exists(marker)) return Map.of();
        Path file = configDir.resolve(name);
        Map<String, Object> moved = Map.of();
        if (Files.isRegularFile(file)) {
            CommentedConfig config = TomlFormat.instance().createParser().parse(file, FileNotFoundAction.THROW_ERROR);
            moved = ConfigMigration.movedDefaults(ConfigMigration.flatten(config));
            if (!moved.isEmpty()) {
                moved.forEach(config::set);
                TomlFormat.instance().createWriter().write(config, file, WritingMode.REPLACE);
                moved.forEach((path, value) -> LOGGER.info("Config migration: {} was the old default and is now {} in {}", path, value, name));
            }
        }
        writeMarker(marker, name);
        return moved;
    }

    /**
     * The same for a world's own copy. A copy made this start already holds what the global file says (that one was
     * handled before), so it only gets the marker: a 32 somebody chose there must not move at the world's next start.
     */
    public static void moveWorldDefaults(Path worldFile, WorldConfigCopy.Outcome outcome) throws IOException {
        String name = worldFile.getFileName().toString();
        switch (outcome) {
            case COPIED -> writeMarker(worldFile.resolveSibling(name + DEFAULTS_MARKER_SUFFIX), name);
            case ALREADY_THERE -> moveOldDefaults(worldFile.getParent(), name);
            case FAILED -> {}
        }
    }

    private static void writeMarker(Path marker, String name) throws IOException {
        Files.writeString(marker, "The changed defaults were applied to " + name + " once. Delete this file to apply them again.\n");
    }

    /**
     * Moves the values of {@code configDir/oldName} into {@code configDir/newName}. Returns the plan that was applied,
     * or empty when there was no old file (already migrated, or a fresh install).
     */
    public static Optional<ConfigMigration.Result> migrate(Path configDir, String oldName, String newName,
            Map<String, ConfigMigration.Entry> entries) throws IOException {
        Path old = configDir.resolve(oldName);
        if (!Files.isRegularFile(old)) return Optional.empty();
        Path target = configDir.resolve(newName);

        CommentedConfig oldConfig = TomlFormat.instance().createParser().parse(old, FileNotFoundAction.THROW_ERROR);
        CommentedConfig targetConfig = Files.isRegularFile(target)
                ? TomlFormat.instance().createParser().parse(target, FileNotFoundAction.THROW_ERROR)
                : TomlFormat.newConfig(java.util.LinkedHashMap::new);
        ConfigMigration.Result result = ConfigMigration.plan(ConfigMigration.flatten(oldConfig),
                ConfigMigration.flatten(targetConfig), entries);

        if (!result.isEmpty()) {
            result.toSet().forEach(targetConfig::set);
            TomlFormat.instance().createWriter().write(targetConfig, target, WritingMode.REPLACE);
        }
        Files.move(old, configDir.resolve(oldName + MIGRATED_SUFFIX), StandardCopyOption.REPLACE_EXISTING);

        result.toSet().forEach((path, value) -> LOGGER.info("Config migration: {} = {} moved from {} to {}", path, value, oldName, newName));
        for (String path : result.clamped()) LOGGER.info("Config migration: {} was out of range and was clamped", path);
        for (String path : result.dropped()) LOGGER.info("Config migration: {} no longer exists and was dropped", path);
        for (String path : result.skipped()) LOGGER.info("Config migration: {} had a value of the wrong type and was skipped", path);
        for (String path : result.kept()) LOGGER.info("Config migration: {} is already set in {}; that value is kept", path, newName);
        LOGGER.info("Config migration: {} value(s) moved from {} to {} ({} clamped, {} dropped, {} skipped, {} kept); the old file is now {}",
                result.toSet().size(), oldName, newName, result.clamped().size(), result.dropped().size(), result.skipped().size(),
                result.kept().size(), oldName + MIGRATED_SUFFIX);
        return Optional.of(result);
    }
}
