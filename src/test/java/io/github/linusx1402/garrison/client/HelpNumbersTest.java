package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Help paragraphs that state a config value take it as a %s argument (from LiveConfig); the default is never written into the lang text. */
class HelpNumbersTest {
    @Test
    void configNumbersComeFromPlaceholdersNotLiterals() throws Exception {
        try (InputStream in = HelpNumbersTest.class.getResourceAsStream("/assets/guardvillagersgarrison/lang/en_us.json")) {
            JsonObject lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            List<String> bad = new ArrayList<>();
            for (Map.Entry<String, List<String>> e : HelpKeys.CONFIG_NUMBERS.entrySet()) {
                String key = HelpKeys.LANG_PREFIX + e.getKey();
                if (!lang.has(key)) {
                    bad.add(key + " missing");
                    continue;
                }
                String text = lang.get(key).getAsString();
                if (!Pattern.compile("%(\\d\\$)?s").matcher(text).find()) bad.add(key + " has no placeholder");
                // Strip the placeholders (they contain digits), then look for the default as a standalone number.
                String rest = text.replaceAll("%(\\d\\$)?s", "");
                for (String literal : e.getValue()) {
                    if (Pattern.compile("(?<![\\w.])" + Pattern.quote(literal) + "(?![\\w.])").matcher(rest).find()) {
                        bad.add(key + " contains the literal " + literal);
                    }
                }
            }
            assertTrue(bad.isEmpty(), "help numbers: " + bad);
        }
    }
}
