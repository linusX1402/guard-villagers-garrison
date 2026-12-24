package io.github.linusx1402.garrison;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import io.github.linusx1402.garrison.config.ConfigMigration;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.junit.jupiter.api.Test;

class GarrisonConfigTest {
    @Test
    void defaultsMatchDesign() {
        assertEquals(100.0, GarrisonConfig.REPUTATION_THRESHOLD.getDefault());
        assertEquals(32, GarrisonConfig.HOME_RADIUS.getDefault());
        assertEquals(96, GarrisonConfig.SETTLEMENT_RADIUS.getDefault());
        assertEquals(160, GarrisonConfig.MAX_RETURN_DISTANCE.getDefault());
        assertEquals(8, GarrisonConfig.CHASE_POST.getDefault());
        assertEquals(32, GarrisonConfig.SCROLL_ORDER_RANGE.getDefault());
    }

    @Test
    void phaseOneDefaultsMatchSpec() {
        assertEquals(5, GarrisonConfig.STUCK_AFTER_FAILURES.getDefault());
        assertEquals(2400, GarrisonConfig.STUCK_RETRY_TICKS.getDefault());
        assertEquals(6000, GarrisonConfig.FOLLOW_HOLD_TIMEOUT_TICKS.getDefault());
        assertEquals(30, GarrisonConfig.TOMBSTONE_DAYS.getDefault());
        assertEquals(64, GarrisonConfig.MAX_PATROL_SPACING.getDefault());
        assertEquals(6000, GarrisonConfig.NO_VILLAGE_CACHE_TICKS.getDefault());
        assertEquals(6, GarrisonConfig.MAX_PATH_SEARCHES_PER_TICK.getDefault());
    }

    @Test
    void phaseTwoSettlementDefaultsMatchSpec() {
        assertEquals(32, GarrisonConfig.VILLAGE_SHAPE_MARGIN.getDefault());
        assertEquals(192, GarrisonConfig.BOARD_SHAPE_REACH.getDefault());
        assertEquals(true, GarrisonConfig.AUTO_DETECT_VILLAGES.getDefault());
        // 96 + 32 = the 128 blocks the spec asks for
        assertEquals(128, GarrisonConfig.SETTLEMENT_RADIUS.getDefault() + GarrisonConfig.VILLAGE_SHAPE_MARGIN.getDefault());
    }

    @Test
    void phaseThreeRosterDefaultsMatchSpec() {
        assertEquals(30, GarrisonConfig.ROSTER_STALE_DAYS.getDefault());
        assertEquals(200, GarrisonConfig.ROSTER_UPDATE_TICKS.getDefault());
    }

    @Test
    void villageBuildingDefaultsMatchDesign() {
        // 30 / 55 / 13 / 2 percent of villages get 0 / 1 / 2 / 3 garrison buildings
        assertEquals(30, GarrisonConfig.COUNT_0.getDefault());
        assertEquals(55, GarrisonConfig.COUNT_1.getDefault());
        assertEquals(13, GarrisonConfig.COUNT_2.getDefault());
        assertEquals(2, GarrisonConfig.COUNT_3.getDefault());
        assertEquals(100, GarrisonConfig.COUNT_0.getDefault() + GarrisonConfig.COUNT_1.getDefault()
                + GarrisonConfig.COUNT_2.getDefault() + GarrisonConfig.COUNT_3.getDefault());
        assertTrue(GarrisonConfig.GARRISON_STREET_WEIGHT.getDefault() > 0);
        assertEquals(0.3, GarrisonConfig.GARRISON_STREET_PROMOTE.getDefault());
        assertEquals(2, GarrisonConfig.WEIGHT_BARRACKS.getDefault());
        assertEquals(1, GarrisonConfig.WEIGHT_GUARD_TOWER.getDefault());
        assertEquals(1, GarrisonConfig.WEIGHT_ARMOURY.getDefault());
    }

    @Test
    void defaultsAreWithinTheirOwnRanges() {
        assertTrue(GarrisonConfig.DECAY_FLOOR.getDefault() > 0 && GarrisonConfig.DECAY_FLOOR.getDefault() < 1);
        assertTrue(GarrisonConfig.REPUTATION_MIN.getDefault() < 0);
        assertTrue(GarrisonConfig.REPUTATION_MAX.getDefault() > GarrisonConfig.REPUTATION_THRESHOLD.getDefault());
    }

    /** Every value and section has a translation key, a comment and a range, and every key is in en_us.json. */
    @Test
    void everyValueHasTranslationKeyCommentAndRange() throws Exception {
        Set<String> lang = langKeys();
        List<String> bad = new ArrayList<>();
        int[] values = {0};
        walk(GarrisonConfig.SPEC.getSpec(), List.of(), bad, lang, values);
        assertEquals(ConfigMigration.entriesOf(GarrisonConfig.SPEC).size(), values[0]);
        assertTrue(values[0] >= 44, "expected every value to be visited, saw " + values[0]);
        assertTrue(bad.isEmpty(), "config entries without key/comment/range or lang entry: " + bad);
    }

    private static void walk(UnmodifiableConfig config, List<String> path, List<String> bad, Set<String> lang, int[] values) {
        for (Map.Entry<String, Object> e : config.valueMap().entrySet()) {
            List<String> p = new ArrayList<>(path);
            p.add(e.getKey());
            String name = String.join(".", p);
            if (e.getValue() instanceof UnmodifiableConfig sub) {
                String key = GarrisonConfig.SPEC.getLevelTranslationKey(p);
                if (key == null) bad.add(name + ": section has no translation key");
                else if (!lang.contains(key)) bad.add(name + ": " + key + " missing in en_us.json");
                if (GarrisonConfig.SPEC.getLevelComment(p) == null) bad.add(name + ": section has no comment");
                walk(sub, p, bad, lang, values);
            } else if (e.getValue() instanceof ModConfigSpec.ValueSpec vs) {
                values[0]++;
                String key = vs.getTranslationKey();
                if (key == null) bad.add(name + ": no translation key");
                else if (!lang.contains(key)) bad.add(name + ": " + key + " missing in en_us.json");
                if (vs.getComment() == null || vs.getComment().isBlank()) bad.add(name + ": no comment");
                // Booleans have no range; every number does.
                if (vs.getRange() == null && !(vs.getDefault() instanceof Boolean)) bad.add(name + ": no range");
            }
        }
    }

    private static Set<String> langKeys() throws Exception {
        try (InputStream in = GarrisonConfigTest.class.getResourceAsStream("/assets/guardvillagersgarrison/lang/en_us.json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().keySet();
        }
    }
}
