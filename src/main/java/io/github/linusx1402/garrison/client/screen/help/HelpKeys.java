package io.github.linusx1402.garrison.client.screen.help;

import java.util.List;
import java.util.Map;

/** The help sections' keys in display order (lang: {@code screen.guardvillagersgarrison.board.help.h.<key>}). Plain strings, so tests can read them. */
public final class HelpKeys {
    public static final String LANG_PREFIX = "screen.guardvillagersgarrison.board.help.";
    public static final String RANK = "rank";
    public static final String SETTLEMENTS = "settlements";
    public static final String OWNERSHIP = "ownership";
    public static final String GUARDS = "guards";
    public static final String GETTING = "getting";
    public static final String PERSONAL = "personal";
    public static final String ORDERS = "orders";
    public static final String SENDING = "sending";
    public static final String MOUNTED = "mounted";
    public static final String ROLES = "roles";
    public static final String STATES = "states";
    public static final String TRUST = "trust";
    public static final String ENCHANTMENTS = "enchantments";
    public static final String ABOUT = "about";

    /** Every section, in the order both screens show them. */
    public static final List<String> ORDER = List.of(RANK, SETTLEMENTS, OWNERSHIP, GUARDS, GETTING, PERSONAL, ORDERS, SENDING, MOUNTED, ROLES, STATES, TRUST, ENCHANTMENTS, ABOUT);

    /**
     * Help paragraphs that quote a config value, with the default numbers each must not contain literally: the lang text
     * takes them as %s arguments filled from LiveConfig (see HelpNumbersTest).
     */
    public static final Map<String, List<String>> CONFIG_NUMBERS = Map.ofEntries(
            Map.entry("states.stuck", List.of("5", "2")),
            Map.entry("states.hold", List.of("5")),
            Map.entry("states.pulled", List.of("160")),
            Map.entry("orders.spacing", List.of("64")),
            Map.entry("sending.reach", List.of("32")),
            Map.entry("settlements.reach", List.of("128", "192")),
            Map.entry("settlements.place", List.of("96", "192")),
            Map.entry("settlements.break", List.of("96")),
            Map.entry("ownership.limit", List.of("3", "64")),
            Map.entry("guards.list", List.of("30")),
            Map.entry("guards.stray", List.of("512")),
            Map.entry("guards.who", List.of("6")),
            Map.entry("getting.caps", List.of("32", "8")),
            Map.entry("getting.recruit", List.of("150", "8", "4")),
            Map.entry("getting.convert", List.of("200")),
            Map.entry("getting.move", List.of("64")),
            Map.entry("personal.camp", List.of("24", "2")),
            Map.entry("personal.list", List.of("8")),
            Map.entry("getting.gear", List.of("10", "5")),
            Map.entry("roles.repair", List.of("25", "16")),
            Map.entry("roles.cooldown", List.of("5")),
            Map.entry("mounted.from", List.of("6", "2")),
            Map.entry("mounted.horses", List.of("16")),
            Map.entry("mounted.scroll", List.of("32")),
            Map.entry("mounted.remount", List.of("6", "10")),
            Map.entry("mounted.duties", List.of("1.5", "8")),
            Map.entry("mounted.follow", List.of("10", "5", "20", "32")),
            Map.entry("mounted.stable", List.of("3")));

    /** The custom enchantments, one help entry each (lang: {@code ...help.ench.<key>}); a test checks them against the data files. */
    public static final List<String> ENCHANTMENT_ENTRIES = List.of("brace", "impaling_charge", "forceful", "heavy_draw", "armour_piercing",
            "concussive_guard", "galloping", "leaping", "fording", "war_barding");

    private HelpKeys() {}
}
