package io.github.linusx1402.garrison.client.screen.help;

import java.util.List;
import java.util.Map;

/** The help sections' keys in display order (lang: {@code screen.guardvillagersgarrison.board.help.h.<key>}). Plain strings, so tests can read them. */
public final class HelpKeys {
    public static final String LANG_PREFIX = "screen.guardvillagersgarrison.board.help.";
    public static final String RANK = "rank";
    public static final String SETTLEMENTS = "settlements";
    public static final String GUARDS = "guards";
    public static final String ORDERS = "orders";
    public static final String ROLES = "roles";
    public static final String STATES = "states";
    public static final String TRUST = "trust";
    public static final String ABOUT = "about";

    /** Every section, in the order both screens show them. */
    public static final List<String> ORDER = List.of(RANK, SETTLEMENTS, GUARDS, ORDERS, ROLES, STATES, TRUST, ABOUT);

    /**
     * Help paragraphs that quote a config value, with the default numbers each must not contain literally: the lang text
     * takes them as %s arguments filled from LiveConfig (see HelpNumbersTest).
     */
    public static final Map<String, List<String>> CONFIG_NUMBERS = Map.of(
            "states.stuck", List.of("5", "2"),
            "states.hold", List.of("5"),
            "states.pulled", List.of("160"),
            "orders.spacing", List.of("64"),
            "settlements.reach", List.of("128", "192"),
            "settlements.place", List.of("96", "192"),
            "settlements.break", List.of("96"),
            "guards.list", List.of("30"));

    private HelpKeys() {}
}
