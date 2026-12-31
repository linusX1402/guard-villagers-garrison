package io.github.linusx1402.garrison.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.file.FileNotFoundAction;
import com.electronwill.nightconfig.toml.TomlFormat;
import io.github.linusx1402.garrison.GarrisonConfig;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigMigrationTest {
    private static final Map<String, ConfigMigration.Entry> ENTRIES = ConfigMigration.entriesOf(GarrisonConfig.SPEC);

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    void entriesCoverTheSpec() {
        assertEquals(100.0, ENTRIES.get("reputation.threshold").def());
        assertEquals(1.0, ENTRIES.get("reputation.threshold").min());
        assertEquals(5, ENTRIES.get("duty.stuckAfterFailures").def());
    }

    @Test
    void valuesThatDifferFromTheDefaultAreCarriedOver() {
        var r = ConfigMigration.plan(map("reputation.threshold", 150.0, "distances.homeRadius", 48,
                "reputation.min", -200.0), Map.of(), ENTRIES);
        assertEquals(map("reputation.threshold", 150.0, "distances.homeRadius", 48), r.toSet());
    }

    @Test
    void numbersAreConvertedToTheSpecType() {
        // TOML writes 150 for a double set to a whole number, and integers may come back as Long
        var r = ConfigMigration.plan(map("reputation.threshold", 150, "distances.homeRadius", 48L), Map.of(), ENTRIES);
        assertEquals(map("reputation.threshold", 150.0, "distances.homeRadius", 48), r.toSet());
    }

    @Test
    void unknownKeysAreDropped() {
        var r = ConfigMigration.plan(map("distances.oldRadius", 10, "gone.section.value", true,
                "distances.homeRadius", 40), Map.of(), ENTRIES);
        assertEquals(map("distances.homeRadius", 40), r.toSet());
        assertEquals(List.of("distances.oldRadius", "gone.section.value"), r.dropped());
    }

    @Test
    void removedSettlementKeysAreDroppedAndOtherSettingsSurvive() {
        String toml = """
                [distances]
                homeRadius = 48
                settlementRadius = 128
                [settlements]
                villageShapeMargin = 64
                boardShapeReach = 256
                autoDetectVillages = false
                [guards]
                settlementGuardCap = 20
                personalGuardCap = 5
                [reputation]
                threshold = 150.0
                """;
        CommentedConfig old = TomlFormat.instance().createParser().parse(toml);
        // migration of an old local file
        var r = ConfigMigration.plan(ConfigMigration.flatten(old), Map.of(), ENTRIES);
        assertEquals(java.util.Set.of("distances.settlementRadius", "settlements.villageShapeMargin", "settlements.boardShapeReach",
                "guards.settlementGuardCap"), new java.util.HashSet<>(r.dropped()));
        assertEquals(map("distances.homeRadius", 48, "settlements.autoDetectVillages", false, "guards.personalGuardCap", 5,
                "reputation.threshold", 150.0), r.toSet());
        // a world config copy that still holds the keys: NeoForge corrects it without losing the other values
        GarrisonConfig.SPEC.correct(old);
        assertTrue(GarrisonConfig.SPEC.isCorrect(old));
        assertEquals(48, ((Number) old.get("distances.homeRadius")).intValue());
        assertEquals(5, ((Number) old.get("guards.personalGuardCap")).intValue());
        assertEquals(false, old.get("settlements.autoDetectVillages"));
        assertEquals(150.0, ((Number) old.get("reputation.threshold")).doubleValue());
    }

    @Test
    void outOfRangeValuesAreClamped() {
        var r = ConfigMigration.plan(map("distances.homeRadius", 1000, "reputation.min", 50.0), Map.of(), ENTRIES);
        assertEquals(128, r.toSet().get("distances.homeRadius"));
        assertEquals(0.0, r.toSet().get("reputation.min"));
        assertEquals(List.of("distances.homeRadius", "reputation.min"), r.clamped());
    }

    @Test
    void wrongTypesAreSkipped() {
        var r = ConfigMigration.plan(map("distances.homeRadius", "forty", "chase.post", 7.5), Map.of(), ENTRIES);
        assertTrue(r.toSet().isEmpty());
        assertEquals(List.of("distances.homeRadius", "chase.post"), r.skipped());
    }

    @Test
    void valuesAlreadySetInTheNewFileAreKept() {
        var r = ConfigMigration.plan(map("distances.homeRadius", 40, "chase.post", 12),
                map("distances.homeRadius", 50, "chase.post", 8), ENTRIES);
        assertEquals(map("chase.post", 12), r.toSet());
        assertEquals(List.of("distances.homeRadius"), r.kept());
    }

    @Test
    void secondRunDoesNothing(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("old-local.toml"), """
                [reputation]
                threshold = 150.0
                min = -200.0
                [distances]
                homeRadius = 500
                [removed]
                thing = 3
                """);
        Optional<ConfigMigration.Result> first = ConfigMigrationFiles.migrate(dir, "old-local.toml", "new-synced.toml", ENTRIES);
        assertTrue(first.isPresent());
        assertEquals(map("reputation.threshold", 150.0, "distances.homeRadius", 128), first.get().toSet());
        assertEquals(List.of("removed.thing"), first.get().dropped());
        assertFalse(Files.exists(dir.resolve("old-local.toml")));
        assertTrue(Files.exists(dir.resolve("old-local.toml" + ConfigMigrationFiles.MIGRATED_SUFFIX)));

        CommentedConfig written = TomlFormat.instance().createParser().parse(dir.resolve("new-synced.toml"), FileNotFoundAction.THROW_ERROR);
        assertEquals(150.0, ((Number) written.get("reputation.threshold")).doubleValue());
        assertEquals(128, ((Number) written.get("distances.homeRadius")).intValue());

        String before = Files.readString(dir.resolve("new-synced.toml"));
        assertTrue(ConfigMigrationFiles.migrate(dir, "old-local.toml", "new-synced.toml", ENTRIES).isEmpty());
        assertEquals(before, Files.readString(dir.resolve("new-synced.toml")));
    }

    @Test
    void secondPlanOverItsOwnResultSetsNothing() {
        Map<String, Object> old = map("reputation.threshold", 150.0, "distances.homeRadius", 48);
        var first = ConfigMigration.plan(old, Map.of(), ENTRIES);
        var second = ConfigMigration.plan(old, first.toSet(), ENTRIES);
        assertTrue(second.isEmpty());
        assertTrue(second.kept().isEmpty());
    }

    @Test
    void oldDefaultHomeRadiusMovesTo16() {
        assertEquals(map("distances.homeRadius", 16), ConfigMigration.movedDefaults(map("distances.homeRadius", 32)));
        assertEquals(map("distances.homeRadius", 16), ConfigMigration.movedDefaults(map("distances.homeRadius", 32L)));
    }

    @Test
    void otherHomeRadiusValuesStay() {
        assertTrue(ConfigMigration.movedDefaults(map("distances.homeRadius", 20)).isEmpty());
        assertTrue(ConfigMigration.movedDefaults(map("distances.homeRadius", 16)).isEmpty());
        assertTrue(ConfigMigration.movedDefaults(map("distances.homeRadius", "32")).isEmpty());
    }

    @Test
    void missingHomeRadiusKeyChangesNothing() {
        assertTrue(ConfigMigration.movedDefaults(map("chase.post", 8)).isEmpty());
    }

    @Test
    void oldDefaultMovesOnceAndALater32Stays(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("new-synced.toml");
        Files.writeString(file, "[distances]\nhomeRadius = 32\n");
        assertEquals(map("distances.homeRadius", 16), ConfigMigrationFiles.moveOldDefaults(dir, "new-synced.toml"));
        assertEquals(16, homeRadius(file));
        assertTrue(Files.exists(dir.resolve("new-synced.toml" + ConfigMigrationFiles.DEFAULTS_MARKER_SUFFIX)));

        // The player chooses 32 on purpose; the next start must leave it.
        Files.writeString(file, "[distances]\nhomeRadius = 32\n");
        assertTrue(ConfigMigrationFiles.moveOldDefaults(dir, "new-synced.toml").isEmpty());
        assertEquals(32, homeRadius(file));
    }

    @Test
    void newFileGetsOnlyTheMarker(@TempDir Path dir) throws Exception {
        assertTrue(ConfigMigrationFiles.moveOldDefaults(dir, "new-synced.toml").isEmpty());
        assertFalse(Files.exists(dir.resolve("new-synced.toml")));
        assertTrue(Files.exists(dir.resolve("new-synced.toml" + ConfigMigrationFiles.DEFAULTS_MARKER_SUFFIX)));
        // The file NeoForge creates later holds 32 chosen by the player: untouched.
        Path file = dir.resolve("new-synced.toml");
        Files.writeString(file, "[distances]\nhomeRadius = 32\n");
        assertTrue(ConfigMigrationFiles.moveOldDefaults(dir, "new-synced.toml").isEmpty());
        assertEquals(32, homeRadius(file));
    }

    private static int homeRadius(Path file) {
        CommentedConfig c = TomlFormat.instance().createParser().parse(file, FileNotFoundAction.THROW_ERROR);
        return ((Number) c.get("distances.homeRadius")).intValue();
    }

    @Test
    void existingWorldCopyMovesOnce(@TempDir Path dir) throws Exception {
        Path world = dir.resolve("world-synced.toml");
        java.nio.file.Files.writeString(world, "[distances]\nhomeRadius = 32\n");
        ConfigMigrationFiles.moveWorldDefaults(world, WorldConfigCopy.Outcome.ALREADY_THERE);
        assertTrue(java.nio.file.Files.readString(world).contains("homeRadius = 16"));
        java.nio.file.Files.writeString(world, "[distances]\nhomeRadius = 32\n");
        ConfigMigrationFiles.moveWorldDefaults(world, WorldConfigCopy.Outcome.ALREADY_THERE);
        assertTrue(java.nio.file.Files.readString(world).contains("homeRadius = 32"));
    }

    @Test
    void newWorldCopyKeepsAChosen32(@TempDir Path dir) throws Exception {
        Path world = dir.resolve("world-synced.toml");
        java.nio.file.Files.writeString(world, "[distances]\nhomeRadius = 32\n");
        ConfigMigrationFiles.moveWorldDefaults(world, WorldConfigCopy.Outcome.COPIED);
        ConfigMigrationFiles.moveWorldDefaults(world, WorldConfigCopy.Outcome.ALREADY_THERE);
        assertTrue(java.nio.file.Files.readString(world).contains("homeRadius = 32"));
    }
}
