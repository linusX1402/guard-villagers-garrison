package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Each container rolls the enchanted-book pool exactly once, and the chiseled bookshelves hold about half a book. */
class BookLootDataTest {
    private static final List<String> STYLES = List.of("plains", "desert", "savanna", "snowy", "taiga");

    private static JsonObject table(String id) throws IOException {
        try (InputStream in = BookLootDataTest.class.getResourceAsStream("/data/guardvillagersgarrison/loot_table/" + id + ".json")) {
            assertNotNull(in, id);
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
    }

    private static boolean isBookPool(JsonObject pool) {
        for (JsonElement e : pool.getAsJsonArray("entries"))
            if (e.toString().contains("enchant_randomly")) return true;
        return false;
    }

    private static double bookChance(String id) throws IOException {
        int count = 0;
        double chance = 0;
        for (JsonElement p : table(id).getAsJsonArray("pools")) {
            JsonObject pool = p.getAsJsonObject();
            if (!isBookPool(pool)) continue;
            count++;
            chance = pool.getAsJsonObject("condition").get("chance").getAsDouble();
        }
        assertEquals(count == 0 ? 0 : 1, count, id + " must hold at most one book pool");
        return count == 0 ? 0 : chance;
    }

    @Test
    void oneBookRollPerContainer() throws IOException {
        for (String base : List.of("chests/village/armoury", "chests/village/barracks", "barrels/village/armoury"))
            assertEquals(0, bookChance(base), base + " is nested by the wrappers and must not roll books itself");
        for (String style : STYLES) {
            assertEquals(0.1, bookChance("chests/village/" + style + "/armoury"), 1e-9, style);
            assertEquals(0.05, bookChance("chests/village/" + style + "/barracks"), 1e-9, style);
            assertEquals(0.05, bookChance("barrels/village/" + style + "/armoury"), 1e-9, style);
            assertEquals(0, bookChance("chests/village/" + style + "/guard_tower"), style);
        }
    }

    @Test
    void chiseledBookshelfHoldsAboutHalfAnEnchantedBook() throws IOException {
        double expected = 0;
        for (JsonElement p : table("shelves/village/chiseled_bookshelf").getAsJsonArray("pools")) {
            JsonObject pool = p.getAsJsonObject();
            double total = 0, enchanted = 0;
            for (JsonElement e : pool.getAsJsonArray("entries")) {
                JsonObject entry = e.getAsJsonObject();
                double weight = entry.has("weight") ? entry.get("weight").getAsDouble() : 1;
                total += weight;
                if (!entry.has("modifier")) continue;
                enchanted += weight;
                for (var level : entry.getAsJsonObject("modifier").getAsJsonObject("enchantments").entrySet())
                    assertTrue(level.getValue().getAsInt() >= 2, "no level I book: " + level.getKey());
            }
            double chance = pool.has("condition") ? pool.getAsJsonObject("condition").get("chance").getAsDouble() : 1;
            expected += pool.get("rolls").getAsDouble() * chance * enchanted / total;
        }
        assertTrue(expected >= 0.4 && expected <= 0.6, "expected enchanted books per shelf: " + expected);
    }
}
