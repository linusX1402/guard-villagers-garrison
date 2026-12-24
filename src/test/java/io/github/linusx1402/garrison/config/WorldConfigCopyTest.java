package io.github.linusx1402.garrison.config;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.file.FileNotFoundAction;
import com.electronwill.nightconfig.toml.TomlFormat;
import io.github.linusx1402.garrison.GarrisonConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorldConfigCopyTest {
    private static final String NAME = "guardvillagersgarrison-synced.toml";
    private static final byte[] GLOBAL = "[guards]\n\tsettlementGuardCap = 7\n# ünïcode comment\r\n".getBytes(StandardCharsets.UTF_8);

    private static final WorldConfigCopy.DefaultsWriter NO_DEFAULTS = file -> {
        throw new AssertionError("defaults must not be written when the global file exists");
    };

    @Test
    void missingWorldFileIsCopiedByteForByte(@TempDir Path dir) throws IOException {
        Path global = dir.resolve("config").resolve(NAME);
        Files.createDirectories(global.getParent());
        Files.write(global, GLOBAL);
        Path world = dir.resolve("saves/World/syncedconfig").resolve(NAME);

        assertEquals(WorldConfigCopy.Outcome.COPIED, WorldConfigCopy.ensure(global, world, NO_DEFAULTS, "World"));
        assertArrayEquals(GLOBAL, Files.readAllBytes(world));
        assertArrayEquals(GLOBAL, Files.readAllBytes(global), "the global file stays as it was");
    }

    @Test
    void existingWorldFileIsUntouched(@TempDir Path dir) throws IOException {
        Path global = dir.resolve(NAME);
        Files.write(global, GLOBAL);
        Path world = dir.resolve("syncedconfig").resolve(NAME);
        Files.createDirectories(world.getParent());
        byte[] own = "[guards]\n\tsettlementGuardCap = 99\n".getBytes(StandardCharsets.UTF_8);
        Files.write(world, own);
        var before = Files.getLastModifiedTime(world);

        assertEquals(WorldConfigCopy.Outcome.ALREADY_THERE, WorldConfigCopy.ensure(global, world, NO_DEFAULTS, "World"));
        assertArrayEquals(own, Files.readAllBytes(world));
        assertEquals(before, Files.getLastModifiedTime(world));
    }

    @Test
    void missingGlobalFileGetsTheDefaultsThenIsCopied(@TempDir Path dir) throws IOException {
        Path global = dir.resolve("config").resolve(NAME);
        Path world = dir.resolve("syncedconfig").resolve(NAME);
        AtomicInteger calls = new AtomicInteger();

        var outcome = WorldConfigCopy.ensure(global, world, file -> {
            calls.incrementAndGet();
            Files.write(file, GLOBAL);
        }, "World");

        assertEquals(WorldConfigCopy.Outcome.COPIED, outcome);
        assertEquals(1, calls.get());
        assertArrayEquals(GLOBAL, Files.readAllBytes(global));
        assertArrayEquals(GLOBAL, Files.readAllBytes(world));
    }

    @Test
    void specDefaultsAreACompleteCorrectConfig(@TempDir Path dir) {
        Path file = dir.resolve(NAME);
        WorldConfigCopy.writeSpecDefaults(GarrisonConfig.SPEC, file);
        CommentedConfig read = TomlFormat.instance().createParser().parse(file, FileNotFoundAction.THROW_ERROR);
        assertTrue(GarrisonConfig.SPEC.isCorrect(read), "NeoForge would not need to correct the written defaults");
        assertEquals(32, ((Number) read.get("guards.settlementGuardCap")).intValue());
    }

    @Test
    void unwritableTargetFailsWithoutException(@TempDir Path dir) throws IOException {
        Path global = dir.resolve(NAME);
        Files.write(global, GLOBAL);
        // A regular file where the world's syncedconfig folder should be: the folder can't be created.
        Path blocker = dir.resolve("syncedconfig");
        Files.write(blocker, new byte[] {1});
        Path world = blocker.resolve(NAME);

        assertEquals(WorldConfigCopy.Outcome.FAILED, WorldConfigCopy.ensure(global, world, NO_DEFAULTS, "World"));
        assertFalse(Files.isDirectory(blocker));
        assertArrayEquals(GLOBAL, Files.readAllBytes(global));
    }

    @Test
    void failingDefaultsFailWithoutException(@TempDir Path dir) {
        Path global = dir.resolve("config").resolve(NAME);
        Path world = dir.resolve("syncedconfig").resolve(NAME);
        var outcome = WorldConfigCopy.ensure(global, world, file -> {
            throw new IOException("disk full");
        }, "World");
        assertEquals(WorldConfigCopy.Outcome.FAILED, outcome);
        assertFalse(Files.exists(world));
    }
}
