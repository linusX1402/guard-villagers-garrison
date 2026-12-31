package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.model.GuardRole;
import java.util.Locale;

/**
 * The filters of the guard lists: All, No duty, Hurt, and a name search. Pure, so it runs headless.
 */
public final class RowFilter {
    private RowFilter() {}

    public enum Filter { ALL, NO_DUTY, HURT }

    /** "Hurt" means health below this share of the maximum. */
    public static final float HURT_BELOW = 0.75f;

    /** Does a guard with this role, health and name pass {@code filter} and the search {@code text} (blank: everything)? */
    public static boolean matches(Filter filter, GuardRole role, float health, float maxHealth, String name, String text) {
        boolean byFilter = switch (filter) {
            case ALL -> true;
            case NO_DUTY -> role == GuardRole.UNASSIGNED || role == GuardRole.HOME;
            case HURT -> hurt(health, maxHealth);
        };
        return byFilter && nameMatches(name, text);
    }

    public static boolean hurt(float health, float maxHealth) {
        return maxHealth > 0 && health / maxHealth < HURT_BELOW;
    }

    /** A blank search matches everything; otherwise a case-insensitive part of the name. */
    public static boolean nameMatches(String name, String text) {
        if (text == null || text.isBlank()) return true;
        return name.toLowerCase(Locale.ROOT).contains(text.strip().toLowerCase(Locale.ROOT));
    }
}
