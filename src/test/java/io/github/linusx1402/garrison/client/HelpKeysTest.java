package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The shared help's section registry: unique keys, in the documented order, each with a heading in the lang file. */
class HelpKeysTest {
    @Test
    void sectionOrderIsFixedAndKeysAreUnique() {
        assertEquals(List.of("rank", "settlements", "ownership", "guards", "getting", "personal", "orders", "sending", "mounted", "roles", "states", "trust", "enchantments", "about"), HelpKeys.ORDER);
        assertEquals(HelpKeys.ORDER.size(), new HashSet<>(HelpKeys.ORDER).size());
    }

    @Test
    void everySectionHasAHeading() throws Exception {
        try (InputStream in = HelpKeysTest.class.getResourceAsStream("/assets/guardvillagersgarrison/lang/en_us.json")) {
            JsonObject lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String key : HelpKeys.ORDER) assertTrue(lang.has(HelpKeys.LANG_PREFIX + "h." + key), "missing heading for " + key);
        }
    }
}
