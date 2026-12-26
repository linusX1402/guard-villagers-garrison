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
 * gives them at the smallest panel (312 px wide: content 284, list column 127, detail column 151, menu card text column 123).
 * Wrapped text may use as many lines as it needs; it only must not contain a word wider than its column.
 * Buttons never wrap, so their labels must fit one detail column. Status lines have three rows of 300 px.
 */
class ScreenTextBudgetTest {
    private static final int GLYPH = 7;
    private static final int PAD = 12;
    private static final int DETAIL_COLUMN = 151;
    private static final int LIST_COLUMN = 127;
    /** Text column of a menu card in the two-column hub (160 px right column of the hub minus icon and padding). */
    private static final int CARD_TEXT_COLUMN = 123;
    /** A card description wraps to two lines; real glyphs average about 5.5 px, and wrapping wastes a tenth. */
    private static final int CARD_DESC_MAX_PX = 2 * CARD_TEXT_COLUMN * 9 / 10;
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
            boolean button = key.matches(SCREEN + "(guard\\.(apply|save|cancel|back|release_confirm|duty\\.(area|post|patrol))"
                    + "|board\\.(confirm|create|rename|cancel|orders|orders_active|delete|delete_confirm|trust_add|menu\\.(standing|guards|territories|trust|settlement|help))|close)");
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

    /**
     * The orders scroll texts are drawn by WrappedOverlay, wrapped to the GUI width minus a margin (320 - 24 = 296 px at the
     * minimum). Every composed text, with the largest numbers, must fit four wrapped lines at worst-case glyph width,
     * and no word may be wider than a line.
     */
    @Test
    void ordersTextsFitWrappedAtWidth320() throws Exception {
        final int line = 296;
        Map<String, com.google.gson.JsonElement> lang = lang();
        List<String> bad = new ArrayList<>();
        String p = "message.guardvillagersgarrison.";
        String height = lang.get(p + "orders.status_height").getAsString()
                .replace("%1$s", "Rectangle").replace("%3$s", "-128").replace("%4$s", "-65").replace("%5$s", "64");
        for (var e : lang.entrySet()) {
            String key = e.getKey();
            if (!key.startsWith(p)) continue;
            if (key.contains(".orders.status.") || key.equals(p + "orders.hint") || key.equals(p + "orders.aim")
                    || key.equals(p + "orders.nothing_there") || key.startsWith(p + "territory.") || key.startsWith(p + "net.")
                    || key.startsWith(p + "camp.")) {
                String text = e.getValue().getAsString();
                if (key.contains(".orders.status.")) {
                    text = height.replace("%2$s", text).replace("%1$s", "128").replace("%2$s", "128");
                    text = text.replace("%1$s", "128");
                } else {
                    text = "Refused: " + text.replace("%1$s", "128").replace("%2$s", "128");
                }
                if (width(text) > 4 * line) bad.add(key + " (" + width(text) + " px)");
                for (String word : text.split("\\s+")) if (width(word) > line) bad.add(key + ": " + word);
            }
        }
        assertTrue(bad.isEmpty(), "orders scroll texts that do not fit wrapped at width 320: " + bad);
    }

    /**
     * M4-S3: while the scroll draws the camp, the mode is shown as "My camp · Rectangle". Every status line must still fit
     * four wrapped lines at width 320 with that longer mode, and the two camp-only lines (hint, elsewhere) on their own.
     */
    @Test
    void campOrdersTextsFitWrappedAtWidth320() throws Exception {
        final int line = 296;
        Map<String, com.google.gson.JsonElement> lang = lang();
        List<String> bad = new ArrayList<>();
        String p = "message.guardvillagersgarrison.orders.";
        String mode = lang.get(p + "status.camp_mode").getAsString().replace("%s", "Rectangle");
        String height = lang.get(p + "status_height").getAsString()
                .replace("%1$s", mode).replace("%3$s", "-128").replace("%4$s", "-65").replace("%5$s", "64");
        for (var e : lang.entrySet()) {
            String key = e.getKey();
            if (!key.startsWith(p + "status.")) continue;
            String text = e.getValue().getAsString();
            if (key.endsWith(".hint_camp") || key.endsWith(".camp_elsewhere")) {
                text = text.replace("%s", "minecraft:the nether");
            } else {
                text = height.replace("%2$s", text.replace("%1$s", "128").replace("%2$s", "128"));
            }
            if (width(text) > 4 * line) bad.add(key + " (" + width(text) + " px)");
            for (String word : text.split("\\s+")) if (width(word) > line) bad.add(key + ": " + word);
        }
        assertTrue(bad.isEmpty(), "camp orders scroll texts that do not fit wrapped at width 320: " + bad);
    }

    /** Menu cards: the label is one line in the text column, the description has no too-wide word and fits two lines. */
    @Test
    void menuCardsFitTheirTextColumn() throws Exception {
        List<String> bad = new ArrayList<>();
        for (var e : lang().entrySet()) {
            String key = e.getKey();
            if (!key.matches(SCREEN + "board\\.menu\\.(standing|guards|territories|trust|settlement|help)(\\.desc)?")) continue;
            String text = e.getValue().getAsString();
            if (key.endsWith(".desc") || key.contains(".guard.recruit.")) {
                for (String word : text.split("\\s+")) if (width(word) > CARD_TEXT_COLUMN) bad.add(key + ": " + word);
                if (text.length() * 11 / 2 > CARD_DESC_MAX_PX) bad.add(key + " needs more than two lines");
            } else if (width(text) > CARD_TEXT_COLUMN) {
                bad.add(key + " is wider than the card text column");
            }
        }
        assertTrue(bad.isEmpty(), "menu card texts that do not fit: " + bad);
    }

    /** Guard command cards sit two per row in the 300 px orders panel: a 134 px card leaves 97 px for text. */
    @Test
    void guardCommandCardsFitTheirTextColumn() throws Exception {
        final int column = 97;
        final int descMax = 2 * column * 9 / 10;
        List<String> bad = new ArrayList<>();
        for (var e : lang().entrySet()) {
            String key = e.getKey();
            if (!key.matches(SCREEN + "guard\\.(card\\.(follow|unfollow|mount|dismount|stay|home|assign|rename|release|recruit|move_in|move_out)(\\.desc)?|recruit\\.(no_reputation|no_slot|no_emeralds)|move\\.(full|no_slot|too_far))")) continue;
            String text = e.getValue().getAsString();
            if (key.endsWith(".desc") || key.contains(".guard.recruit.") || key.contains(".guard.move.")) {
                for (String word : text.split("\\s+")) if (width(word) > column) bad.add(key + ": " + word);
                if (text.length() * 11 / 2 > descMax) bad.add(key + " needs more than two lines");
            } else if (width(text) > column) {
                bad.add(key + " is wider than the card text column");
            }
        }
        assertTrue(bad.isEmpty(), "guard card texts that do not fit: " + bad);
    }

    /**
     * Guard list rows (127 px column, 15 px icon gutter): the fixed words of a row line come first and must fit before
     * the owner name starts; the unloaded row lines and the kind lines of the header fit one line, and the notes wrap.
     */
    @Test
    void guardRowAndKindTextsFit() throws Exception {
        final int rowText = LIST_COLUMN - 15 - 6;
        List<String> bad = new ArrayList<>();
        for (var e : lang().entrySet()) {
            String key = e.getKey();
            if (!key.matches(SCREEN + "guard\\.(row_kind\\.(village|owned|owned_you|personal|personal_you|stray)|not_loaded|row_last_duty|row_stuck)")) continue;
            String text = e.getValue().getAsString();
            String fixed = text.contains("%s") ? text.substring(0, text.indexOf("%s")) : text;
            // The fixed words never get cut; only the owner name after them may be.
            int need = width(fixed);
            if (need > rowText) bad.add(key + " = " + text);
        }
        assertTrue(bad.isEmpty(), "row texts whose fixed words leave no room: " + bad);
        for (String key : List.of("last_seen", "last_duty", "dimension.the_nether", "seen_dimension", "unloaded_hint", "stuck_when_seen", "owner", "owner_you", "settlement", "origin", "kind", "kind.village", "kind.settlement", "kind.personal", "kind.stray", "stray_hint", "stray_pending_hint")) {
            for (String word : lang().get(SCREEN + "guard." + key).getAsString().split("\\s+")) {
                assertTrue(width(word) <= DETAIL_COLUMN, "guard." + key + ": " + word);
            }
        }
        for (String key : List.of("guards_unloaded", "no_guards_join", "no_guards", "no_guards_how")) {
            for (String word : lang().get(SCREEN + "board." + key).getAsString().split("\\s+")) {
                assertTrue(width(word) <= LIST_COLUMN, "board." + key + ": " + word);
            }
        }
    }

    /** Activity labels are cut to one line in the narrowest list (about 97 px in the hub's left column): keep them short. */
    @Test
    void activityLabelsAreShort() throws Exception {
        List<String> bad = new ArrayList<>();
        for (var e : lang().entrySet()) {
            if (!e.getKey().matches(SCREEN + "board\\.activity\\.(trade|cure|hostile_kill|raid|hurt_villager|kill_villager|kill_guard)")) continue;
            if (e.getValue().getAsString().length() > 24) bad.add(e.getKey());
        }
        assertTrue(bad.isEmpty(), "activity labels too long: " + bad);
    }

    /** Guide headings are one line between a 16 px icon and the fold chevron; the narrowest content column is 284 px. */
    @Test
    void helpHeadingsFitOneLineAndParagraphsHaveNoWideWord() throws Exception {
        List<String> bad = new ArrayList<>();
        String prefix = SCREEN + "board.help.";
        for (var e : lang().entrySet()) {
            if (!e.getKey().startsWith(prefix)) continue;
            String text = e.getValue().getAsString();
            if (e.getKey().startsWith(prefix + "h.") && width(text) > 284 - 20 - 10) bad.add(e.getKey() + " is wider than one line");
            // Role lines are 12 px sprite + 4 px gap narrower than the content.
            for (String word : text.split("\\s+")) if (width(word) > 284 - 16) bad.add(e.getKey() + ": " + word);
        }
        assertTrue(bad.isEmpty(), "help texts that do not fit: " + bad);
    }

    /** The map legend wraps under a map as narrow as 110 px; its four labels fit two lines of that width and the tooltips stay short. */
    @Test
    void mapTextsAreShort() throws Exception {
        final int legendPx = 110 - (8 + 3) * 2 - 13 - 2 * 7;
        List<String> bad = new ArrayList<>();
        int legend = 0;
        for (var e : lang().entrySet()) {
            String key = e.getKey();
            if (key.startsWith(SCREEN + "board.map.legend.")) legend += width(e.getValue().getAsString());
            if (key.startsWith(SCREEN + "board.map.tip.") && e.getValue().getAsString().length() > 40) bad.add(key + " is too long for a tooltip line");
        }
        if (legend > 2 * 3 * legendPx) bad.add("legend labels need " + legend + " px, two lines have " + 2 * 3 * legendPx);
        assertTrue(bad.isEmpty(), "map texts that do not fit: " + bad);
    }

    /** The board prompt's buttons get the whole content width (284 px at the smallest panel); Join carries a 32-character name. */
    @Test
    void boardPromptButtonsFitTheContentWidth() throws Exception {
        final int content = 284;
        Map<String, com.google.gson.JsonElement> lang = lang();
        List<String> bad = new ArrayList<>();
        String join = lang.get(SCREEN + "board.prompt.join").getAsString().replace("%s", "W".repeat(32));
        if (width(join) + PAD > content) bad.add("board.prompt.join with a 32-character name");
        String found = lang.get(SCREEN + "board.prompt.found").getAsString();
        if (width(found) + PAD > content) bad.add("board.prompt.found");
        assertTrue(bad.isEmpty(), "prompt buttons wider than the content: " + bad);
    }

    /** The Garrison card on the Settlement page (inset in the smallest 284 px content): no word is wider than the inset. */
    @Test
    void garrisonCardWordsFitTheInset() throws Exception {
        final int inset = 284 - 8;
        List<String> bad = new ArrayList<>();
        for (var e : lang().entrySet()) {
            if (!e.getKey().startsWith(SCREEN + "board.garrison_card.")) continue;
            for (String word : e.getValue().getAsString().split("\\s+")) if (width(word) > inset) bad.add(e.getKey() + ": " + word);
        }
        assertTrue(bad.isEmpty(), "garrison card words wider than the inset: " + bad);
    }

    /** The Settlement page's dissolve buttons each fit a row of their own at the smallest panel (284 px). */
    @Test
    void dissolveButtonsFitTheContentWidth() throws Exception {
        final int content = 284;
        Map<String, com.google.gson.JsonElement> lang = lang();
        List<String> bad = new ArrayList<>();
        for (String key : List.of("board.settlement.dissolve", "board.settlement.dissolve_confirm", "board.cancel")) {
            if (width(lang.get(SCREEN + key).getAsString()) + PAD > content) bad.add(key);
        }
        assertTrue(bad.isEmpty(), "dissolve buttons wider than the content: " + bad);
    }

    /**
     * M4-S4: the Personal Guards screen. Its button labels (three to a row at the narrowest panel, so a third of 284 px
     * minus the padding) and the state words of a row (this screen's list spans the content: 284 px minus icon, distance and margins, leaving about 200) never get cut, and the server
     * messages of the screen fit the status line.
     */
    @Test
    void personalGuardsTextsFit() throws Exception {
        final int thirdOfContent = (284 - 4) / 3;
        List<String> bad = new ArrayList<>();
        for (var e : lang().entrySet()) {
            String key = e.getKey();
            String text = e.getValue().getAsString();
            if (key.matches(SCREEN + "personal\\.(cmd\\..*|recall_all|yes|no)") && width(text) + PAD > thirdOfContent) bad.add(key + " = " + text);
            if (key.matches(SCREEN + "personal\\.state\\..*") && width(text) > 200) bad.add(key + " = " + text);
            // Help, Set up camp here, Break camp share the grid: two columns of the narrowest content must hold each label.
            if (key.matches(SCREEN + "personal\\.(help|camp_set_up|camp_break)") && width(text) + PAD > (284 - 2) / 2) bad.add(key + " = " + text);
            if (key.matches(SCREEN + "personal\\.(break_confirm|map_no_camp)") && width(text) > 3 * 280) bad.add(key + " = " + text);
            if (key.startsWith("message.guardvillagersgarrison.personal.")
                    && width("Refused: " + text.replace("%s", "128")) > STATUS_ROWS_PX) bad.add(key);
        }
        assertTrue(bad.isEmpty(), "personal guards texts that do not fit: " + bad);
    }
}
