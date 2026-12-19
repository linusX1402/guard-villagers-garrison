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

/**
 * Guards the screens against cut-off text without needing a client: the fixed lang strings are measured with a
 * worst-case glyph width (7 px; the vanilla font advances 6 px at most for ASCII) against the space the layout
 * gives them at the smallest panel (312 px wide: content 288, list column 129, detail column 153).
 * Wrapped text may use as many lines as it needs; it only must not contain a word wider than its column.
 * Buttons never wrap, so their labels must fit one detail column. Status lines have three rows of 300 px.
 */
class ScreenTextBudgetTest {
    private static final int GLYPH = 7;
    private static final int PAD = 12;
    private static final int DETAIL_COLUMN = 153;
    private static final int LIST_COLUMN = 129;
    private static final int STATUS_ROWS_PX = 3 * 300;
    private static final String SCREEN = "screen.guardvillagersgarrison.";

    private static Map<String, com.google.gson.JsonElement> lang() throws Exception {
        try (InputStream in = ScreenTextBudgetTest.class.getResourceAsStream("/assets/guardvillagersgarrison/lang/en_us.json")) {
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            return json.asMap();
        }
    }

    private static int width(String s) {
        return s.length() * GLYPH;
    }

    @Test
    void buttonLabelsFitOneDetailColumn() throws Exception {
        List<String> tooWide = new ArrayList<>();
        for (var e : lang().entrySet()) {
            String key = e.getKey();
            boolean button = key.matches(SCREEN + "(guard\\.(follow|stop|stay|home|assign|rename|release|release_confirm|next_territory|next_role|next_post|page\\..*)"
                    + "|board\\.(confirm|create|rename|baton|baton_active|delete|delete_confirm|trust_add|tab\\..*)|close)");
            if (button && width(e.getValue().getAsString()) + PAD > DETAIL_COLUMN) tooWide.add(key + " = " + e.getValue().getAsString());
        }
        assertTrue(tooWide.isEmpty(), "button labels wider than a detail column: " + tooWide);
    }

    @Test
    void noWordIsWiderThanTheNarrowestColumn() throws Exception {
        List<String> tooWide = new ArrayList<>();
        for (var e : lang().entrySet()) {
            if (!e.getKey().startsWith(SCREEN)) continue;
            for (String word : e.getValue().getAsString().split("\\s+")) {
                if (width(word) > LIST_COLUMN) tooWide.add(e.getKey() + ": " + word);
            }
        }
        assertTrue(tooWide.isEmpty(), "words wider than the list column: " + tooWide);
    }

    @Test
    void serverMessagesFitTheStatusLine() throws Exception {
        List<String> tooLong = new ArrayList<>();
        int prefix = width("Refused: ");
        for (var e : lang().entrySet()) {
            if (!e.getKey().startsWith("message.guardvillagersgarrison.")) continue;
            if (width(e.getValue().getAsString()) + prefix > STATUS_ROWS_PX) tooLong.add(e.getKey());
        }
        assertTrue(tooLong.isEmpty(), "messages that need more than three status rows: " + tooLong);
    }
}
