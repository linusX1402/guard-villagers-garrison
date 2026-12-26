package io.github.linusx1402.garrison.rules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What happens to the members of a dissolved settlement (spec Phase 3, "Dissolve"): village guards (no owner) become
 * strays; owned members go back to their owners as personal guards while the owner has free personal slots, oldest
 * membership first; the rest lose their owner and become strays. Pure, for unit tests; used by the dissolve and by the
 * repair of a guard that loads after its settlement is gone.
 */
public final class DissolveRule {
    private DissolveRule() {}

    public enum Outcome {
        /** Keeps its owner, leaves the settlement, HOME at the old centre. */
        PERSONAL,
        /** No owner, no membership, UNASSIGNED: it wanders and may drift to a village. */
        STRAY
    }

    /**
     * One member of the dissolved settlement.
     *
     * @param memberSince overworld game time it joined; 0 (migrated, unknown) or less counts as the oldest
     */
    public record Member(UUID guard, Optional<UUID> owner, long memberSince) {}

    /** Oldest first; memberSince 0 (unknown) counts as oldest; ties by uuid so the result never depends on order. */
    static final Comparator<Member> OLDEST_FIRST = Comparator.<Member>comparingLong(m -> Math.max(0L, m.memberSince()))
            .thenComparing(Member::guard);

    /**
     * @param members     the settlement's members (each guard once)
     * @param personalNow personal guards each owner has now (an owner missing from the map has none)
     * @param cap         {@code personalGuardCap}
     * @return the outcome for every member, in input order
     */
    public static Map<UUID, Outcome> decide(List<Member> members, Map<UUID, Integer> personalNow, int cap) {
        Map<UUID, List<Member>> byOwner = new LinkedHashMap<>();
        for (Member m : members) m.owner().ifPresent(o -> byOwner.computeIfAbsent(o, k -> new ArrayList<>()).add(m));
        Map<UUID, Outcome> decided = new HashMap<>();
        byOwner.forEach((owner, owned) -> {
            owned.sort(OLDEST_FIRST);
            int free = Math.max(0, cap - personalNow.getOrDefault(owner, 0));
            for (Member m : owned) {
                if (free > 0) {
                    decided.put(m.guard(), Outcome.PERSONAL);
                    free--;
                } else {
                    decided.put(m.guard(), Outcome.STRAY);
                }
            }
        });
        Map<UUID, Outcome> out = new LinkedHashMap<>();
        for (Member m : members) out.put(m.guard(), decided.getOrDefault(m.guard(), Outcome.STRAY));
        return out;
    }

    /**
     * A guard that loads as a member of a gone settlement with no saved outcome: unowned → stray; owned → personal
     * while its owner has a free personal slot now, else stray.
     *
     * @param personalNow the owner's personal guards now, not counting this guard
     */
    public static Outcome fallback(boolean owned, int personalNow, int cap) {
        return owned && SettlementCaps.hasRoom(personalNow, cap) ? Outcome.PERSONAL : Outcome.STRAY;
    }
}
