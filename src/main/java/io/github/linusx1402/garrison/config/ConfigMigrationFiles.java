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

    private ConfigMigrationFiles() {}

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
