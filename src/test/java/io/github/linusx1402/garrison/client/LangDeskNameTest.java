package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The block is called the Scribe's Desk; no visible text may still say "Garrison Board" (ids and keys keep "board"). */
class LangDeskNameTest {
    @Test
    void noTextSaysGarrisonBoard() throws Exception {
        try (InputStream in = LangDeskNameTest.class.getResourceAsStream("/assets/guardvillagersgarrison/lang/en_us.json")) {
            JsonObject lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            List<String> bad = new ArrayList<>();
            for (Map.Entry<String, ?> e : lang.asMap().entrySet()) {
                String text = lang.get(e.getKey()).getAsString();
                if (text.contains("Garrison Board")) bad.add(e.getKey());
            }
            assertTrue(bad.isEmpty(), "still named Garrison Board: " + bad);
        }
    }
}
