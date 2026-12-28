package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StableLootDataTest {
    private static final String NS = "guardvillagersgarrison:";

    private static JsonArray pools(String id, int count) throws IOException {
        try (InputStream in = StableLootDataTest.class.getResourceAsStream("/data/guardvillagersgarrison/loot_table/" + id + ".json")) {
            assertNotNull(in, id);
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                JsonArray pools = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("pools");
                assertEquals(count, pools.size(), id);
                return pools;
            }
        }
    }

    /** Weights per entry name (nested table or item; "empty" for nothing), summed over entries with the same name. */
    private static Map<String, Integer> weights(JsonObject pool) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (JsonElement element : pool.getAsJsonArray("entries")) {
            JsonObject entry = element.getAsJsonObject();
            String name = entry.has("name") ? entry.get("name").getAsString().replace("minecraft:", "")
                    : entry.has("value") ? entry.get("value").getAsString() : "empty";
            out.merge(name, entry.has("weight") ? entry.get("weight").getAsInt() : 1, Integer::sum);
        }
        return out;
    }

    private static void assertRolls(JsonObject pool, int min, int max) {
        JsonElement rolls = pool.get("rolls");
        if (min == max) assertEquals(min, rolls.getAsInt());
        else {
            assertEquals(min, rolls.getAsJsonObject().get("min").getAsInt());
            assertEquals(max, rolls.getAsJsonObject().get("max").getAsInt());
        }
    }

    private static double chance(JsonObject pool) {
        return pool.getAsJsonObject("condition").get("chance").getAsDouble();
    }

    @Test
    void groundFloorBarrel() throws IOException {
        JsonObject pool = pools("barrels/village/plains/stable", 1).get(0).getAsJsonObject();
        assertRolls(pool, 1, 2);
        assertEquals(Map.of("iron_nugget", 8, "coal", 6, "charcoal", 6, "raw_iron", 4, "flint", 3, "stick", 3, "iron_ingot", 2,
                "iron_chain", 2, "empty", 6), weights(pool));
    }

    @Test
    void loftBarrelPicksOneOfThreePlainsTables() throws IOException {
        JsonObject pool = pools("barrels/village/plains/stable_loft", 1).get(0).getAsJsonObject();
        assertRolls(pool, 1, 1);
        assertEquals(Map.of(NS + "barrels/village/plains/barracks_loft", 1, NS + "barrels/village/plains/guard_tower", 1,
                NS + "barrels/village/plains/armoury", 1), weights(pool));
    }

    @Test
    void chest() throws IOException {
        JsonArray pools = pools("chests/village/plains/stable", 3);
        JsonObject goods = pools.get(0).getAsJsonObject();
        assertRolls(goods, 2, 4);
        assertEquals(java.util.Set.of("leather", "string", "lead", "wheat", "apple", "carrot", "iron_ingot", "hay_block",
                "emerald", "golden_carrot", "name_tag"), weights(goods).keySet());
        JsonObject saddle = pools.get(1).getAsJsonObject();
        assertEquals(0.25, chance(saddle));
        assertEquals(Map.of("saddle", 1), weights(saddle));
        JsonObject armour = pools.get(2).getAsJsonObject();
        assertEquals(0.3, chance(armour));
        assertEquals(Map.of("leather_horse_armor", 160, "copper_horse_armor", 120, "golden_horse_armor", 80,
                "iron_horse_armor", 80), weights(armour));
        int total = 0, enchanted = 0;
        for (JsonElement element : armour.getAsJsonArray("entries")) {
            JsonObject entry = element.getAsJsonObject();
            int weight = entry.get("weight").getAsInt();
            total += weight;
            if (!entry.has("modifier")) continue;
            enchanted += weight;
            Map<String, JsonElement> enchantments = entry.getAsJsonObject("modifier").getAsJsonObject("enchantments").asMap();
            assertEquals(1, enchantments.size());
            enchantments.forEach((id, level) -> {
                assertEquals(1, level.getAsInt(), id);
                org.junit.jupiter.api.Assertions.assertTrue(java.util.Set.of(NS + "galloping", NS + "leaping", NS + "fording", NS + "war_barding").contains(id), id);
            });
        }
        assertEquals(total, enchanted * 10);
    }

    @Test
    void desert_stable_barrels_have_no_food() throws IOException {
        JsonObject ground = pools("barrels/village/desert/stable", 1).get(0).getAsJsonObject();
        assertRolls(ground, 1, 2);
        assertEquals(Map.of("iron_nugget", 8, "coal", 6, "charcoal", 6, "raw_iron", 4, "flint", 3, "stick", 3, "iron_ingot", 2,
                "iron_chain", 2, "empty", 6), weights(ground));
        JsonObject loft = pools("barrels/village/desert/stable_loft", 1).get(0).getAsJsonObject();
        assertRolls(loft, 1, 1);
        assertEquals(Map.of(NS + "barrels/village/desert/barracks_loft", 1, NS + "barrels/village/desert/guard_tower", 1,
                NS + "barrels/village/desert/armoury", 1), weights(loft));
    }

    @Test
    void desert_back_chest_has_no_horse_armour() throws IOException {
        JsonArray pools = pools("chests/village/desert/stable", 2);
        assertFalse(pools.toString().contains("horse_armor"));
        JsonObject saddle = pools.get(0).getAsJsonObject();
        assertEquals(0.25, chance(saddle));
        assertEquals(Map.of("saddle", 1), weights(saddle));
        JsonObject goods = pools.get(1).getAsJsonObject();
        assertRolls(goods, 2, 4);
        assertEquals(Set.of("cactus", "lead", "leather", "string", "brown_wool", "white_wool", "brown_carpet", "white_carpet",
                "emerald", "name_tag"), weights(goods).keySet());
        assertCounts(goods, Map.of("cactus", "1-3", "lead", "1-1", "leather", "1-3", "string", "1-3", "brown_wool", "1-2",
                "white_wool", "1-2", "brown_carpet", "1-2", "white_carpet", "1-2", "emerald", "1-1", "name_tag", "1-1"));
    }

    @Test
    void desert_fletcher_chest_contents() throws IOException {
        JsonArray pools = pools("chests/village/desert/stable_fletcher", 4);
        JsonObject goods = pools.get(0).getAsJsonObject();
        assertRolls(goods, 2, 5);
        assertEquals(Set.of("arrow", "flint", "feather", "stick", "string"), weights(goods).keySet());
        assertCounts(goods, Map.of("arrow", "4-12", "flint", "1-4", "feather", "1-4", "stick", "2-6", "string", "1-3"));
        for (int i = 1; i <= 2; i++) {
            JsonObject weapon = pools.get(i).getAsJsonObject();
            assertEquals(0.2, chance(weapon));
            assertEquals(Map.of(i == 1 ? "bow" : "crossbow", 1), weights(weapon));
        }
        assertEquals(Map.of(NS + "village/tipped_arrows/desert", 40, "empty", 60), weights(pools.get(3).getAsJsonObject()));
    }

    /** Count range of each item entry as "min-max". */
    private static void assertCounts(JsonObject pool, Map<String, String> expected) {
        Map<String, String> counts = new LinkedHashMap<>();
        for (JsonElement element : pool.getAsJsonArray("entries")) {
            JsonObject entry = element.getAsJsonObject();
            String range = "1-1";
            if (entry.has("modifier")) {
                JsonObject count = entry.getAsJsonObject("modifier").getAsJsonObject("count");
                range = count.get("min").getAsInt() + "-" + count.get("max").getAsInt();
            }
            counts.put(entry.get("name").getAsString().replace("minecraft:", ""), range);
        }
        assertEquals(expected, counts);
    }

    @Test
    void pot() throws IOException {
        JsonObject pool = pools("pots/village/decorated_pot", 1).get(0).getAsJsonObject();
        assertRolls(pool, 1, 1);
        Map<String, Integer> weights = weights(pool);
        int total = weights.values().stream().mapToInt(Integer::intValue).sum();
        assertEquals(400, total);
        assertEquals(24, weights.get("book")); // 6%
        assertEquals(32, weights.get("splash_potion")); // 8%, two potions
        assertEquals(48, weights.get("emerald")); // 12%
        assertEquals(32, weights.get("gold_nugget")); // 8%
        assertEquals(20, weights.get("iron_ingot")); // 5%
        assertEquals(12, weights.get("gold_ingot")); // 3%
        assertEquals(80, weights.get("empty")); // 20%
        assertEquals(152, total - 24 - 32 - 48 - 32 - 20 - 12 - 80); // 38% clutter
        int strength = 0, swiftness = 0;
        for (JsonElement element : pool.getAsJsonArray("entries")) {
            JsonObject entry = element.getAsJsonObject();
            if (!entry.toString().contains("splash_potion")) continue;
            String potion = entry.getAsJsonObject("modifier").get("id").getAsString();
            if (potion.equals("minecraft:strength")) strength += entry.get("weight").getAsInt();
            if (potion.equals("minecraft:swiftness")) swiftness += entry.get("weight").getAsInt();
        }
        assertEquals(16, strength);
        assertEquals(16, swiftness);
    }
}
