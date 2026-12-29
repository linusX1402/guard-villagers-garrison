package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** No lang text calls a guard "it". Horses, camels, items and the like may stay "it". */
class LangPronounTest {
    private static final Pattern GUARD = Pattern.compile("\\bguards?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern IT = Pattern.compile("\\b(it|its|it's)\\b", Pattern.CASE_INSENSITIVE);
    /** A sentence that also names one of these things can use "it" for that thing. */
    private static final Pattern OTHER_NOUN = Pattern.compile(
        "\\b(horses?|camels?|mounts?|items?|arrows?|shields?|potions?|pouch|sword|armou?r|weapon|bow|crossbow|"
            + "scroll|book|name tag|bell|bed|chest|barrel|banner|desk|board|map|emeralds?|trade|button|page|screen|"
            + "list|setting|village|settlement|territory|building|stable|barracks|tower|armoury|enchantment|slot|spear|rank|"
            + "order|dismount|post|camp|area|route)\\b",
        Pattern.CASE_INSENSITIVE);

    /** Exact keys whose "it" is not a guard, each with the reason. */
    private static final Map<String, String> ALLOWED = Map.ofEntries(
        Map.entry("commands.guardvillagersgarrison.territory.deleted", "its = the deleted territory"),
        Map.entry("message.guardvillagersgarrison.camp.broken", "its = the camp"),
        Map.entry("message.guardvillagersgarrison.order.recruit_not_manager", "its = the settlement named by %s"),
        Map.entry("message.guardvillagersgarrison.zone.outskirts", "its = the village whose outskirts these are"),
        Map.entry("screen.guardvillagersgarrison.board.players.blacklist.what", "its = the settlement"),
        Map.entry("screen.guardvillagersgarrison.personal.break_confirm", "its = the camp"),
        Map.entry("screen.guardvillagersgarrison.personal.camp_break_tip", "its = the camp"),
        Map.entry("screen.guardvillagersgarrison.board.help.personal.camp_break", "its = the camp"));

    /** Returns the sentences that mention a guard and use "it" without naming another thing. */
    static List<String> flagged(String text) {
        List<String> out = new ArrayList<>();
        if (!GUARD.matcher(text).find()) return out;
        for (String sentence : text.split("(?<=[.!?])\\s+")) {
            if (GUARD.matcher(sentence).find() && IT.matcher(sentence).find() && !OTHER_NOUN.matcher(sentence).find()) {
                out.add(sentence);
            }
        }
        return out;
    }

    @Test
    void noLangTextCallsAGuardIt() throws Exception {
        try (InputStream in = LangPronounTest.class.getResourceAsStream("/assets/guardvillagersgarrison/lang/en_us.json")) {
            JsonObject lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            List<String> bad = new ArrayList<>();
            for (Map.Entry<String, com.google.gson.JsonElement> e : lang.entrySet()) {
                if (ALLOWED.containsKey(e.getKey())) continue;
                for (String s : flagged(e.getValue().getAsString())) bad.add(e.getKey() + ": " + s);
            }
            assertTrue(bad.isEmpty(), "a guard is called \"it\" in:\n" + String.join("\n", bad));
        }
    }

    @Test
    void checkerCatchesAGuardCalledIt() {
        assertEquals(1, flagged("A guard runs away when it is hurt.").size());
        assertEquals(1, flagged("A guard keeps its cool.").size());
    }

    @Test
    void checkerLeavesOtherThingsAlone() {
        assertTrue(flagged("A guard can ride a horse and it stays calm.").isEmpty());
        assertTrue(flagged("Hand the guard an item and use it.").isEmpty());
        assertFalse(flagged("Guards fight until it is over.").isEmpty());
    }
}
