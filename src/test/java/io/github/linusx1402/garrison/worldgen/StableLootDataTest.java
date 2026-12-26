package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        assertEquals(Map.of("leather_horse_armor", 120, "copper_horse_armor", 90, "golden_horse_armor", 60,
                "iron_horse_armor", 60), weights(armour));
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
                org.junit.jupiter.api.Assertions.assertTrue(java.util.Set.of(NS + "galloping", NS + "leaping", NS + "war_barding").contains(id), id);
            });
        }
        assertEquals(total, enchanted * 10);
    }

    @Test
    void pot() throws IOException {
        JsonObject pool = pools("pots/village/decorated_pot", 1).get(0).getAsJsonObject();
        assertRolls(pool, 1, 1);
        Map<String, Integer> weights = weights(pool);
        int total = weights.values().stream().mapToInt(Integer::intValue).sum();
        assertEquals(400, total);
        assertEquals(12, weights.get("book")); // 3%
        assertEquals(20, weights.get("splash_potion")); // 5%, two potions
        assertEquals(20, weights.get("emerald")); // 5%
        assertEquals(180, weights.get("empty")); // 45%
        assertEquals(168, total - 12 - 20 - 20 - 180); // 42% clutter
        int strength = 0, swiftness = 0;
        for (JsonElement element : pool.getAsJsonArray("entries")) {
            JsonObject entry = element.getAsJsonObject();
            if (!entry.toString().contains("splash_potion")) continue;
            String potion = entry.getAsJsonObject("modifier").get("id").getAsString();
            if (potion.equals("minecraft:strength")) strength += entry.get("weight").getAsInt();
            if (potion.equals("minecraft:swiftness")) swiftness += entry.get("weight").getAsInt();
        }
        assertEquals(10, strength);
        assertEquals(10, swiftness);
    }
}
