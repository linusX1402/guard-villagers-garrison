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
    private static final Pattern STARTS_WITH_IT = Pattern.compile("^\\W*(it|its|it's)\\b", Pattern.CASE_INSENSITIVE);
    /** Exact keys whose "it" is not a guard, each with the reason. */
    private static final Map<String, String> ALLOWED = Map.ofEntries(
        Map.entry("commands.guardvillagersgarrison.territory.deleted", "its = the deleted territory"),
        Map.entry("guardvillagersgarrison.configuration.reputation.hostileReputation.tooltip", "its = the settlement"),
        Map.entry("guardvillagersgarrison.configuration.mounted.camelSpeedFactor.tooltip", "riding it = the camel"),
        Map.entry("message.guardvillagersgarrison.order.route_too_short", "it = the route"),
        Map.entry("screen.guardvillagersgarrison.guard.nothing_to_guard", "it = the territory"),
        Map.entry("screen.guardvillagersgarrison.board.prompt.found_desc", "its = the new settlement"),
        Map.entry("screen.guardvillagersgarrison.board.territory_steps", "defend it = the territory"),
        Map.entry("screen.guardvillagersgarrison.board.nothing_to_guard.tip", "It = the territory"),
        Map.entry("screen.guardvillagersgarrison.board.place.route_short", "it = the route"),
        Map.entry("screen.guardvillagersgarrison.board.settlement.claim_desc", "its = the settlement"),
        Map.entry("screen.guardvillagersgarrison.board.help.rank.hostile", "its = the settlement"),
        Map.entry("screen.guardvillagersgarrison.board.help.ownership.blacklist", "its = the settlement"),
        Map.entry("screen.guardvillagersgarrison.board.help.guards.orders_own", "with it = with the rank"),
        Map.entry("screen.guardvillagersgarrison.board.help.guards.join", "to it = the village"),
        Map.entry("screen.guardvillagersgarrison.board.help.getting.move_rules", "its = the settlement"),
        Map.entry("screen.guardvillagersgarrison.board.help.getting.move_out", "It = the Move out action"),
        Map.entry("screen.guardvillagersgarrison.board.help.getting.release_to", "it = the settlement"),
        Map.entry("screen.guardvillagersgarrison.board.help.personal.rows", "It = the list of rows"),
        Map.entry("screen.guardvillagersgarrison.board.help.personal.camp_guards", "its = the camp"),
        Map.entry("screen.guardvillagersgarrison.board.help.personal.camp_route", "It, on it = the patrol route"),
        Map.entry("screen.guardvillagersgarrison.board.help.sending.post", "its = the post"),
        Map.entry("screen.guardvillagersgarrison.board.help.mounted.pair.orders", "gave it = gave the Dismount order"),
        Map.entry("screen.guardvillagersgarrison.board.help.roles.intro", "it = the role"),
        Map.entry("screen.guardvillagersgarrison.board.help.roles.reload", "reloads it = the crossbow"),
        Map.entry("screen.guardvillagersgarrison.board.help.roles.open_camel", "its = the camel"),
        Map.entry("screen.guardvillagersgarrison.board.help.ench.brace.tip", "use it = the Brace spear"),
        Map.entry("message.guardvillagersgarrison.camp.broken", "its = the camp"),
        Map.entry("message.guardvillagersgarrison.order.recruit_not_manager", "its = the settlement named by %s"),
        Map.entry("message.guardvillagersgarrison.zone.outskirts", "its = the village whose outskirts these are"),
        Map.entry("screen.guardvillagersgarrison.board.players.blacklist.what", "its = the settlement"),
        Map.entry("screen.guardvillagersgarrison.personal.break_confirm", "its = the camp"),
        Map.entry("screen.guardvillagersgarrison.personal.camp_break_tip", "its = the camp"),
        Map.entry("screen.guardvillagersgarrison.board.help.personal.camp_break", "its = the camp"));

    /** Returns the sentences with a guard and "it", and the sentences that start with It/Its right after a sentence about a guard. */
    static List<String> flagged(String text) {
        List<String> out = new ArrayList<>();
        if (!GUARD.matcher(text).find()) return out;
        boolean previousHadGuard = false;
        for (String sentence : text.split("(?<=[.!?])\\s+")) {
            boolean guard = GUARD.matcher(sentence).find();
            if ((guard && IT.matcher(sentence).find()) || (previousHadGuard && STARTS_WITH_IT.matcher(sentence).find())) out.add(sentence);
            previousHadGuard = guard;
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
    void checkerCatchesItNextToAnotherNoun() {
        assertEquals(1, flagged("A guard driving a camel is faster when catching up with the one it follows.").size());
        assertEquals(1, flagged("A guard can ride a horse and it stays calm.").size());
    }

    @Test
    void checkerCatchesAFollowUpSentenceStartingWithIt() {
        assertEquals(1, flagged("Hand the guard a name. It is kept until you clear it.").size());
        assertEquals(1, flagged("A guard rests. Its health returns.").size());
    }

    @Test
    void checkerIgnoresTextsWithoutAGuardAndItBeforeAnyGuard() {
        assertTrue(flagged("The camp is yours. It stays until you break it.").isEmpty());
        assertTrue(flagged("It is quiet. A guard waits.").isEmpty());
        assertFalse(flagged("Guards fight until it is over.").isEmpty());
    }
}
