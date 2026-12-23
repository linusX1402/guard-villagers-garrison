package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;

/**
 * Moves a guard saved before the ownership model ({@code model_version} missing, {@link GuardDuty#LEGACY}) to the current
 * model, once per guard (spec "Existing worlds"; DECISIONS.md, Guard ownership). The result always carries
 * {@link GuardDuty#MODEL_VERSION}, so a migrated guard is never migrated again. Pure: the world is read through
 * {@link Lookups}.
 *
 * <ul>
 *   <li>R1 a stored commander is never touched.</li>
 *   <li>R2 claimed, with a territory role whose territory and settlement exist: owned member of that settlement.</li>
 *   <li>R3 every other claimed guard: personal (no membership); role, home and follow kept.</li>
 *   <li>R4 unclaimed HOME guard whose home lies in a VILLAGE settlement: unowned member of it; role and home kept.</li>
 *   <li>R5 unclaimed, with a valid territory role: unowned member of the territory's settlement.</li>
 *   <li>R6 every other unclaimed guard: stray. Role UNASSIGNED; home, territory, post and route cleared; leader kept.</li>
 * </ul>
 */
public final class DutyMigration {
    private DutyMigration() {}

    /** Which rule applied; {@link #CURRENT} for a duty that needed no migration. */
    public enum Rule { CURRENT, R2_OWNED_MEMBER, R3_PERSONAL, R4_VILLAGE_MEMBER, R5_ASSIGNED_MEMBER, R6_STRAY }

    public record Result(GuardDuty duty, Rule rule) {}

    /** A settlement found at a position. */
    public record Found(UUID id, SettlementKind kind) {}

    /** What the migration needs to know about the world. */
    public interface Lookups {
        /** The territory's settlement id, only when both the territory and its settlement exist. */
        Optional<UUID> territorySettlement(UUID territory);

        /** The settlement covering {@code pos}, if any. */
        Optional<Found> settlementAt(GlobalPos pos);
    }

    /** The live world: territories and settlements of {@code data}. */
    public static Lookups live(GarrisonData data) {
        return new Lookups() {
            @Override
            public Optional<UUID> territorySettlement(UUID territory) {
                return data.territory(territory).map(Territory::settlementId).filter(id -> data.settlement(id).isPresent());
            }

            @Override
            public Optional<Found> settlementAt(GlobalPos pos) {
                return data.settlementAt(pos.dimension(), pos.pos()).map((Settlement s) -> new Found(s.id(), s.kind()));
            }
        };
    }

    /** {@code now} is overworld game time, the member-since of a guard that becomes a member. */
    public static Result migrate(GuardDuty duty, Lookups lookups, long now) {
        if (duty.modelVersion() >= GuardDuty.MODEL_VERSION) return new Result(duty, Rule.CURRENT);
        Optional<UUID> assigned = territoryRole(duty.role()) ? duty.territoryId().flatMap(lookups::territorySettlement)
                : Optional.empty();
        GuardDuty current = duty.withModelVersion(GuardDuty.MODEL_VERSION);
        if (duty.commander().isPresent()) {
            if (assigned.isPresent()) return new Result(join(current, assigned.get(), now), Rule.R2_OWNED_MEMBER);
            return new Result(current.withMembership(current.membership().left()), Rule.R3_PERSONAL);
        }
        if (duty.role() == GuardRole.HOME && duty.home().isPresent()) {
            Optional<Found> at = lookups.settlementAt(duty.home().get());
            if (at.isPresent() && at.get().kind() == SettlementKind.VILLAGE) {
                return new Result(join(current, at.get().id(), now), Rule.R4_VILLAGE_MEMBER);
            }
        }
        if (assigned.isPresent()) return new Result(join(current, assigned.get(), now), Rule.R5_ASSIGNED_MEMBER);
        GuardDuty stray = new GuardDuty(GuardRole.UNASSIGNED, Optional.empty(), duty.leader(), Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), duty.membership().left(), GuardDuty.MODEL_VERSION);
        return new Result(stray, Rule.R6_STRAY);
    }

    private static GuardDuty join(GuardDuty duty, UUID settlement, long now) {
        return duty.withMembership(duty.membership().joined(settlement, now));
    }

    static boolean territoryRole(GuardRole role) {
        return role == GuardRole.AREA || role == GuardRole.POST || role == GuardRole.PATROL;
    }
}
