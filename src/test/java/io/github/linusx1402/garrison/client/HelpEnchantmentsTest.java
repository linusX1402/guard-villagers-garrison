package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Every custom enchantment in the data files has an entry in the help book's Enchantments section, and nothing else is listed. */
class HelpEnchantmentsTest {
    private static final String LANG = "/assets/guardvillagersgarrison/lang/en_us.json";

    @Test
    void everyEnchantmentFileHasAHelpEntry() throws Exception {
        Path root = Paths.get("").toAbsolutePath();
        while (!Files.isDirectory(root.resolve("src/main/resources/data")) && root.getParent() != null) root = root.getParent();
        Path dir = root.resolve("src/main/resources/data/guardvillagersgarrison/enchantment");
        Set<String> files = new TreeSet<>();
        try (Stream<Path> s = Files.list(dir)) {
            s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json")).forEach(n -> files.add(n.substring(0, n.length() - 5)));
        }
        assertEquals(files, new TreeSet<>(HelpKeys.ENCHANTMENT_ENTRIES), "HelpKeys.ENCHANTMENT_ENTRIES must list every enchantment file");
    }

    @Test
    void entriesHaveTextsAndTheHeading() throws Exception {
        try (InputStream in = HelpEnchantmentsTest.class.getResourceAsStream(LANG)) {
            JsonObject lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            List<String> missing = new ArrayList<>();
            for (String key : HelpKeys.ENCHANTMENT_ENTRIES) {
                if (!lang.has(HelpKeys.LANG_PREFIX + "ench." + key)) missing.add(key);
            }
            for (String key : HelpKeys.ENCHANTMENT_ENTRIES) {
                if (!lang.has(HelpKeys.LANG_PREFIX + "ench." + key + ".values")) missing.add(key + ".values");
            }
            for (String type : List.of("spear", "crossbow", "shield", "horse")) {
                if (!lang.has(HelpKeys.LANG_PREFIX + "ench.type." + type)) missing.add("type." + type);
            }
            if (!lang.has(HelpKeys.LANG_PREFIX + "ench.intro")) missing.add("intro");
            assertTrue(missing.isEmpty(), "missing enchantment help texts: " + missing);
        }
    }

    @Test
    void enchantmentTextsAreNotConfigNumberEntries() {
        // Config-fed numbers reach the enchantment texts through HelpEnchantValues, not through HelpKeys.CONFIG_NUMBERS, so no enchantment key may be listed there.
        for (String key : HelpKeys.ENCHANTMENT_ENTRIES) {
            assertTrue(!HelpKeys.CONFIG_NUMBERS.containsKey("ench." + key), key);
        }
    }
}
