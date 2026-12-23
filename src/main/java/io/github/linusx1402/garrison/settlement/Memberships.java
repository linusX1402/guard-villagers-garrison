package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Which settlement a guard belongs to (Phase 3 "Model"). Membership is explicit and saved on the guard; where the guard
 * stands decides nothing about it. The only position lookup left for a guard is {@link #actingSettlement}, and only for a
 * guard that is no member: it says where that guard may join, never what it belongs to.
 */
public final class Memberships {
    private Memberships() {}

    /** The settlement the duty is a member of, only while that settlement still exists. */
    public static Optional<Settlement> settlementOf(GarrisonData data, GuardDuty duty) {
        return duty.membership().settlement().flatMap(data::settlement);
    }

    /** True when the duty is a member of a settlement that still exists. A membership of a gone settlement counts as none. */
    public static boolean isMember(GarrisonData data, GuardDuty duty) {
        return settlementOf(data, duty).isPresent();
    }

    /** True when the duty is a member of {@code settlement}. */
    public static boolean isMemberOf(GuardDuty duty, UUID settlement) {
        return duty.membership().settlement().filter(settlement::equals).isPresent();
    }

    /**
     * The settlement the guard acts for: its member settlement if it is a member. Otherwise the join candidate, the
     * settlement at the guard's position. This is the only place where a guard's position is looked up; it decides where
     * a non-member may join, never what it belongs to. Interim until M3b-S3 (explicit move in/out and caps).
     */
    public static Optional<Settlement> actingSettlement(GarrisonData data, Guard guard) {
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        Optional<Settlement> member = settlementOf(data, duty);
        if (member.isPresent()) return member;
        return data.settlementAt(guard.level().dimension(), guard.blockPosition());
    }

    /** The duty as a member of {@code settlement} since {@code now}; clears the pending flag and keeps the origin. */
    public static GuardDuty joined(GuardDuty duty, UUID settlement, long now) {
        return duty.withMembership(duty.membership().joined(settlement, now));
    }

    /** The duty without a membership; keeps the origin. */
    public static GuardDuty left(GuardDuty duty) {
        return duty.withMembership(duty.membership().left());
    }

    /** Makes the guard a member of {@code settlement} (memberSince = overworld game time). Server only. */
    public static void join(Guard guard, Settlement settlement) {
        if (!(guard.level() instanceof ServerLevel level)) return;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        GuardDuties.set(guard, joined(duty, settlement.id(), Rosters.now(level.getServer())));
    }

    /** Ends the guard's membership; an owned guard becomes personal, an unowned one a stray. Server only. */
    public static void leave(Guard guard) {
        if (!(guard.level() instanceof ServerLevel)) return;
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        if (!duty.membership().isMember()) return;
        GuardDuties.set(guard, left(duty));
    }
}
