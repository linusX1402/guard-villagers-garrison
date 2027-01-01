package io.github.linusx1402.garrison.naming;

import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import tallestegg.guardvillagers.common.entities.Guard;

/** Reads and writes the stored gender of a guard (server side). */
public final class GuardGenders {
    private GuardGenders() {}

    /**
     * The stored gender. A guard without one but with a name gets the gender that name gives, stored now, so a later rename cannot
     * change it. A guard without a name gets NEUTRAL and nothing is stored, so its generated name can still set the gender.
     */
    public static GuardGender of(Guard guard) {
        Optional<GuardGender> stored = guard.getData(ModAttachments.GUARD_GENDER);
        if (stored.isPresent()) return stored.get();
        if (!guard.hasCustomName()) return GuardGender.NEUTRAL;
        GuardGender derived = GuardGender.resolve(stored, guard.hasCustomName() ? guard.getCustomName().getString() : null);
        guard.setData(ModAttachments.GUARD_GENDER, Optional.of(derived));
        return derived;
    }

    public static void set(Guard guard, GuardGender gender) {
        guard.setData(ModAttachments.GUARD_GENDER, Optional.of(gender));
    }
}
