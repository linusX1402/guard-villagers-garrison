package io.github.linusx1402.garrison.naming;

import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import tallestegg.guardvillagers.common.entities.Guard;

/** Reads and writes the stored gender of a guard (server side). */
public final class GuardGenders {
    private GuardGenders() {}

    /** The stored gender; a guard without one gets the gender its current name gives, stored now, so a later rename cannot change it. */
    public static GuardGender of(Guard guard) {
        Optional<GuardGender> stored = guard.getData(ModAttachments.GUARD_GENDER);
        if (stored.isPresent()) return stored.get();
        GuardGender derived = GuardGender.resolve(stored, guard.hasCustomName() ? guard.getCustomName().getString() : null);
        guard.setData(ModAttachments.GUARD_GENDER, Optional.of(derived));
        return derived;
    }

    public static void set(Guard guard, GuardGender gender) {
        guard.setData(ModAttachments.GUARD_GENDER, Optional.of(gender));
    }
}
