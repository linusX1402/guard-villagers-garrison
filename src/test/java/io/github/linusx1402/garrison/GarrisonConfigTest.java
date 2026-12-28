package io.github.linusx1402.garrison;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        assertEquals(3, GarrisonConfig.WEIGHT_STABLE.getDefault());
        ModConfigSpec.ValueSpec stable = GarrisonConfig.SPEC.getSpec().get(List.of("villageBuildings", "stable"));
        assertTrue(stable.test(0) && stable.test(50));
        assertFalse(stable.test(-1) || stable.test(51));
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

    @Test
    void mountedDefaultsMatchSpec() {
        assertEquals(true, GarrisonConfig.MOUNTED_GUARDS_IN_VILLAGES.getDefault());
        assertEquals(true, GarrisonConfig.STABLE_GUARD_MOUNTED.getDefault());
        assertEquals(2, GarrisonConfig.MOUNTED_GUARDS_PER_VILLAGE.getDefault());
        assertEquals(8, GarrisonConfig.MOUNTED_SPAWN_SEARCH_RADIUS.getDefault());
        assertEquals(16, GarrisonConfig.MOUNT_SEARCH_RADIUS.getDefault());
        assertEquals(400, GarrisonConfig.MOUNT_WALK_TIMEOUT_TICKS.getDefault());
        assertEquals(6, GarrisonConfig.REMOUNT_RADIUS.getDefault());
        assertEquals(200, GarrisonConfig.REMOUNT_TIMEOUT_TICKS.getDefault());
        assertEquals(1.0, GarrisonConfig.MOUNTED_SPEED_FACTOR.getDefault());
        assertEquals(12, GarrisonConfig.MOUNTED_RANGED_DISTANCE.getDefault());
        assertEquals(10, GarrisonConfig.MOUNTED_FOLLOW_START_DISTANCE.getDefault());
        assertEquals(5, GarrisonConfig.MOUNTED_FOLLOW_STOP_DISTANCE.getDefault());
        assertEquals(20, GarrisonConfig.MOUNTED_CATCH_UP_DISTANCE.getDefault());
        assertEquals(32, GarrisonConfig.MOUNTED_FOLLOW_TELEPORT_DISTANCE.getDefault());
        assertEquals(1.5, GarrisonConfig.MOUNTED_DETOUR_FACTOR.getDefault());
        assertEquals(8, GarrisonConfig.MOUNTED_DETOUR_SLACK.getDefault());
        assertEquals(0.5, GarrisonConfig.MOUNTED_AREA_MIN_SHARE.getDefault());
        assertEquals(96, GarrisonConfig.MOUNTED_CHECK_MAX_DISTANCE.getDefault());
        assertEquals(1200, GarrisonConfig.MOUNTED_CHECK_CACHE_TICKS.getDefault());
        assertEquals(30, GarrisonConfig.RIDE_BLOCKERS_HIGHLIGHT_SECONDS.getDefault());
        assertEquals(6, GarrisonConfig.RECRUIT_MOUNTED_SURCHARGE.getDefault());
        assertEquals(0.05, GarrisonConfig.SPAWN_ARMOUR_ENCHANT_CHANCE.getDefault());
        assertTrue(GarrisonConfig.SPAWN_ARMOUR_ENCHANT_CHANCE.getSpec().test(0.05) && !GarrisonConfig.SPAWN_ARMOUR_ENCHANT_CHANCE.getSpec().test(0.06));
        assertTrue(GarrisonConfig.SPAWN_ARMOUR_ENCHANT_CHANCE.getSpec().test(0.0) && !GarrisonConfig.SPAWN_ARMOUR_ENCHANT_CHANCE.getSpec().test(-0.01));
    }

    @Test
    void raidRewardKeys() {
        assertEquals(40.0, GarrisonConfig.REWARD_RAID_FIRST.getDefault());
        assertEquals(15.0, GarrisonConfig.REWARD_RAID_PER_LEVEL.getDefault());
        assertTrue(GarrisonConfig.REWARD_RAID_FIRST.getSpec().test(1000.0) && !GarrisonConfig.REWARD_RAID_FIRST.getSpec().test(1000.1));
        assertTrue(GarrisonConfig.REWARD_RAID_PER_LEVEL.getSpec().test(500.0) && !GarrisonConfig.REWARD_RAID_PER_LEVEL.getSpec().test(500.1));
        assertFalse(GarrisonConfig.REWARD_RAID_FIRST.getSpec().test(-0.1));
    }

    @Test
    void guardHealthAndRegenKeys() {
        assertEquals(30.0, GarrisonConfig.GUARD_HEALTH.getDefault());
        assertEquals(5.0, GarrisonConfig.GUARD_HEALTH_HARD_BONUS.getDefault());
        assertEquals(30, GarrisonConfig.REGEN_DELAY_SECONDS.getDefault());
        assertEquals(2, GarrisonConfig.REGEN_INTERVAL_SECONDS.getDefault());
        assertTrue(GarrisonConfig.GUARD_HEALTH.getSpec().test(1.0) && !GarrisonConfig.GUARD_HEALTH.getSpec().test(0.5));
        assertTrue(GarrisonConfig.GUARD_HEALTH_HARD_BONUS.getSpec().test(0.0) && !GarrisonConfig.GUARD_HEALTH_HARD_BONUS.getSpec().test(1025.0));
        assertTrue(GarrisonConfig.REGEN_DELAY_SECONDS.getSpec().test(600) && !GarrisonConfig.REGEN_DELAY_SECONDS.getSpec().test(0));
        assertTrue(GarrisonConfig.REGEN_INTERVAL_SECONDS.getSpec().test(0) && !GarrisonConfig.REGEN_INTERVAL_SECONDS.getSpec().test(601));
    }

    @Test
    void supportKeys() {
        assertEquals(15, GarrisonConfig.CLERIC_RAID_HEAL_SECONDS.getDefault());
        assertEquals(15, GarrisonConfig.BELL_BUFF_SECONDS.getDefault());
        assertEquals(1, GarrisonConfig.BELL_BUFF_LEVEL.getDefault());
        assertEquals(48, GarrisonConfig.BELL_BUFF_RADIUS.getDefault());
        assertEquals(32, GarrisonConfig.BELL_BUFF_HOSTILE_RADIUS.getDefault());
        assertEquals(60, GarrisonConfig.BELL_BUFF_COOLDOWN_SECONDS.getDefault());
        assertTrue(GarrisonConfig.CLERIC_RAID_HEAL_SECONDS.getSpec().test(0) && !GarrisonConfig.CLERIC_RAID_HEAL_SECONDS.getSpec().test(601));
        assertTrue(GarrisonConfig.BELL_BUFF_SECONDS.getSpec().test(0) && !GarrisonConfig.BELL_BUFF_SECONDS.getSpec().test(601));
        assertTrue(GarrisonConfig.BELL_BUFF_LEVEL.getSpec().test(5) && !GarrisonConfig.BELL_BUFF_LEVEL.getSpec().test(0) && !GarrisonConfig.BELL_BUFF_LEVEL.getSpec().test(6));
        assertTrue(GarrisonConfig.BELL_BUFF_RADIUS.getSpec().test(128) && !GarrisonConfig.BELL_BUFF_RADIUS.getSpec().test(129));
        assertTrue(GarrisonConfig.BELL_BUFF_HOSTILE_RADIUS.getSpec().test(1) && !GarrisonConfig.BELL_BUFF_HOSTILE_RADIUS.getSpec().test(0));
        assertTrue(GarrisonConfig.BELL_BUFF_COOLDOWN_SECONDS.getSpec().test(3600) && !GarrisonConfig.BELL_BUFF_COOLDOWN_SECONDS.getSpec().test(3601));
    }

    @Test
    void avoidPortalsKey() {
        assertEquals(true, GarrisonConfig.AVOID_PORTALS.getDefault());
    }
}
