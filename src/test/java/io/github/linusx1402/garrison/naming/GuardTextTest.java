package io.github.linusx1402.garrison.naming;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

class GuardTextTest {
    private static JsonObject lang() throws Exception {
        try (var in = GuardTextTest.class.getClassLoader().getResourceAsStream("assets/guardvillagersgarrison/lang/en_us.json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static Set<String> placeholders(String text) {
        Set<String> out = new HashSet<>();
        Matcher m = Pattern.compile("%(\\d+\\$)?s").matcher(text);
        int next = 1;
        while (m.find()) out.add(m.group(1) == null ? (next++) + "$" : m.group(1));
        return out;
    }

    @Test
    void variantKeysMatchTheLangFile() throws Exception {
        JsonObject lang = lang();
        Set<String> withMale = new HashSet<>(), withFemale = new HashSet<>();
        for (String key : lang.keySet()) {
            if (key.endsWith(".male")) withMale.add(key.substring(0, key.length() - 5));
            if (key.endsWith(".female")) withFemale.add(key.substring(0, key.length() - 7));
        }
        assertEquals(withMale, withFemale, "every .male needs a .female and the other way round");
        assertEquals(GuardText.VARIANTS, withMale, "GuardText.VARIANTS must list exactly the keys with variants");
        for (String base : withMale) {
            assertTrue(lang.has(base), "no neutral text for " + base);
            Set<String> expected = placeholders(lang.get(base).getAsString());
            assertEquals(expected, placeholders(lang.get(base + ".male").getAsString()), base + ".male");
            assertEquals(expected, placeholders(lang.get(base + ".female").getAsString()), base + ".female");
        }
    }

    @Test
    void picksTheVariantByGenderAndFallsBackToNeutral() {
        String key = GuardText.VARIANTS.iterator().next();
        assertEquals(key + ".male", ((TranslatableContents) GuardText.of(key, GuardGender.MALE, "x").getContents()).getKey());
        assertEquals(key + ".female", ((TranslatableContents) GuardText.of(key, "Layla").getContents()).getKey());
        assertEquals(key, ((TranslatableContents) GuardText.of(key, GuardGender.NEUTRAL).getContents()).getKey());
        assertEquals(key, ((TranslatableContents) GuardText.of(key, "Some Renamed Guard").getContents()).getKey());
        assertEquals("other.key", ((TranslatableContents) GuardText.of("other.key", GuardGender.MALE).getContents()).getKey());
    }
}
