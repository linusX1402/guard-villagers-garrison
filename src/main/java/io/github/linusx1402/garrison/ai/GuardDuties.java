package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import tallestegg.guardvillagers.common.entities.Guard;

/** The one place that writes a guard's duty, so the saved roster always follows a change at once. */
public final class GuardDuties {
    private GuardDuties() {}

    /** Sets the duty and updates the guard's roster entry (server side; on a client only the attachment is set). */
    public static void set(Guard guard, GuardDuty duty) {
        guard.setData(ModAttachments.GUARD_DUTY, duty);
        Rosters.update(guard);
    }

    /**
     * The duty of a guard that is not in a level yet (worldgen). No roster write: a worldgen thread must not touch
     * GarrisonData. The roster picks the guard up when it joins a level.
     */
    public static void initial(Guard guard, GuardDuty duty) {
        guard.setData(ModAttachments.GUARD_DUTY, duty);
    }
}
