package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.linusx1402.garrison.client.screen.help.HelpRecipes;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The help's recipe definitions must match the recipe JSON files the server really uses. */
class HelpRecipesTest {
    private static JsonObject read(String name) throws Exception {
        try (InputStream in = HelpRecipesTest.class.getResourceAsStream("/data/guardvillagersgarrison/recipe/" + name + ".json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static String ingredient(JsonElement e) {
        return e.getAsString();
    }

    private static void sameResult(JsonObject json, HelpRecipes.Def def) {
        JsonObject result = json.getAsJsonObject("result");
        assertEquals(result.get("id").getAsString(), def.result());
        assertEquals(result.has("count") ? result.get("count").getAsInt() : 1, def.count());
    }

    @Test
    void boardMatchesJson() throws Exception {
        JsonObject json = read("garrison_board");
        HelpRecipes.Def def = HelpRecipes.BOARD;
        assertEquals("minecraft:crafting_shaped", json.get("type").getAsString());
        assertFalse(def.shapeless());
        JsonArray pattern = json.getAsJsonArray("pattern");
        JsonObject key = json.getAsJsonObject("key");
        assertEquals(pattern.size(), def.height());
        assertEquals(pattern.get(0).getAsString().length(), def.width());
        List<String> cells = new ArrayList<>();
        for (JsonElement row : pattern) {
            assertEquals(def.width(), row.getAsString().length());
            for (char c : row.getAsString().toCharArray()) cells.add(c == ' ' ? "" : ingredient(key.get(String.valueOf(c))));
        }
        assertEquals(cells, def.cells());
        sameResult(json, def);
    }

    @Test
    void scrollMatchesJson() throws Exception {
        JsonObject json = read("orders_scroll");
        HelpRecipes.Def def = HelpRecipes.ORDERS_SCROLL;
        assertEquals("minecraft:crafting_shapeless", json.get("type").getAsString());
        assertEquals(true, def.shapeless());
        List<String> ingredients = new ArrayList<>();
        for (JsonElement e : json.getAsJsonArray("ingredients")) ingredients.add(ingredient(e));
        assertEquals(ingredients, def.ingredients());
        sameResult(json, def);
    }
}
