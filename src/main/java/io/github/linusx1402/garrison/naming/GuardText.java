package io.github.linusx1402.garrison.naming;

import java.util.Set;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;

/**
 * Texts about one guard that need a pronoun: {@code key.male} and {@code key.female} next to the neutral {@code key}.
 * The server cannot see the lang file, so the keys that have variants are listed in {@link #VARIANTS} (a unit test compares
 * the list with en_us.json), and the variant is chosen by that list on both sides, never by a lookup in the language table.
 */
public final class GuardText {
    /** Every base key that has a {@code .male} and a {@code .female} variant in the lang file. */
    public static final Set<String> VARIANTS = Set.of(
            "screen.guardvillagersgarrison.personal.dismiss_confirm",
            "screen.guardvillagersgarrison.guard.page.assign.intro",
            "screen.guardvillagersgarrison.guard.release_warning",
            "screen.guardvillagersgarrison.guard.stray_hint",
            "screen.guardvillagersgarrison.guard.assign_move_in_first");

    private GuardText() {}

    public static MutableComponent of(String key, GuardGender gender, Object... args) {
        boolean variant = gender != GuardGender.NEUTRAL && VARIANTS.contains(key);
        return Component.translatable(variant ? key + "." + gender.suffix() : key, args);
    }

    /** The gender comes from the guard's display name ("Ulf", "Ulf the Grim", "Ulf #2"). */
    public static MutableComponent of(String key, String displayName, Object... args) {
        return of(key, GuardNames.genderOf(displayName), args);
    }
}
