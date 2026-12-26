package io.github.linusx1402.garrison.data;

import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardNumber;
import io.github.linusx1402.garrison.model.RosterEntry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The saved roster: one entry per guard that is a member of a settlement or owned by a player (strays are on no
 * roster), with indexes by settlement and by owner and the fixed {@link GuardNumbers} kept in step. Pure: no server,
 * unit-testable.
 */
public final class Roster {
    private final Map<UUID, RosterEntry> entries = new LinkedHashMap<>();
    private final Map<UUID, Set<UUID>> bySettlement = new LinkedHashMap<>();
    private final Map<UUID, Set<UUID>> byOwner = new LinkedHashMap<>();
    private final GuardNumbers numbers = new GuardNumbers();

    public Roster() {}

    public Roster(Collection<RosterEntry> saved) {
        this(saved, List.of());
    }

    /** Guards with a saved number get it back first; the others that need one are numbered in the saved order. */
    public Roster(Collection<RosterEntry> saved, Collection<GuardNumber> savedNumbers) {
        Map<UUID, Integer> known = new HashMap<>();
        savedNumbers.forEach(n -> known.put(n.guard(), n.number()));
        for (RosterEntry e : saved) {
            Integer n = known.get(e.guard());
            if (n != null && group(e) != null) numbers.restore(e.guard(), group(e), e.name(), n);
        }
        saved.forEach(this::put);
    }

    /** The guard's fixed number among guards with the same name, 0 when it has none. */
    public int number(UUID guard) {
        return numbers.number(guard);
    }

    public List<GuardNumber> numbers() {
        return numbers.saved();
    }

    /** The guards a number is unique among: the settlement of a member, else the owner's personal guards; null for a stray. */
    private static UUID group(RosterEntry e) {
        return e.settlement().or(e::owner).orElse(null);
    }

    public Optional<RosterEntry> get(UUID guard) {
        return Optional.ofNullable(entries.get(guard));
    }

    public Collection<RosterEntry> all() {
        return List.copyOf(entries.values());
    }

    public int size() {
        return entries.size();
    }

    /** Members of the settlement, owned or not. */
    public List<RosterEntry> members(UUID settlement) {
        return lookup(bySettlement.get(settlement), e -> true);
    }

    /** The player's personal guards: owned and a member of no settlement. */
    public List<RosterEntry> personal(UUID owner) {
        return lookup(byOwner.get(owner), e -> e.settlement().isEmpty());
    }

    /** Everything the player owns: personal guards and owned members. */
    public List<RosterEntry> owned(UUID owner) {
        return lookup(byOwner.get(owner), e -> true);
    }

    /**
     * How many guards the player owns (personal guards and owned members, loaded or not) that were recruited from
     * {@code settlement}: the count the next recruit from there pays the cost step for.
     */
    public int ownedFrom(UUID owner, UUID settlement) {
        return lookup(byOwner.get(owner), e -> e.origin().filter(settlement::equals).isPresent()).size();
    }

    private List<RosterEntry> lookup(Set<UUID> ids, Predicate<RosterEntry> keep) {
        if (ids == null) return List.of();
        List<RosterEntry> out = new ArrayList<>(ids.size());
        for (UUID id : ids) {
            RosterEntry e = entries.get(id);
            if (e != null && keep.test(e)) out.add(e);
        }
        return out;
    }

    /** Adds or replaces the entry; a stray entry removes the guard instead. Returns whether anything changed. */
    public boolean put(RosterEntry entry) {
        if (entry.kind() == GuardKind.STRAY) return remove(entry.guard());
        RosterEntry before = entries.put(entry.guard(), entry);
        if (entry.equals(before)) return false;
        if (before != null) unindex(before);
        index(entry);
        numbers.put(entry.guard(), group(entry), entry.name());
        return true;
    }

    public boolean remove(UUID guard) {
        RosterEntry before = entries.remove(guard);
        if (before == null) return false;
        unindex(before);
        numbers.remove(guard);
        return true;
    }

    /**
     * The settlement is gone: its owned members become personal entries, its unowned members leave the roster.
     * Returns whether anything changed.
     */
    public boolean removeSettlement(UUID settlement) {
        Set<UUID> ids = bySettlement.get(settlement);
        if (ids == null) return false;
        for (UUID id : List.copyOf(ids)) {
            RosterEntry e = entries.get(id);
            if (e != null) put(e.withoutSettlement());
        }
        bySettlement.remove(settlement);
        return true;
    }

    /**
     * The settlement is gone and nothing decided for its members yet (load fix-up): its unowned members are strays and
     * leave the roster; owned members stay until the guard loads. Returns whether anything changed.
     */
    public boolean removeUnownedOf(UUID settlement) {
        boolean changed = false;
        for (RosterEntry e : members(settlement)) {
            if (e.owner().isEmpty()) changed |= remove(e.guard());
        }
        return changed;
    }

    /** Settlement ids that entries point to. */
    public Set<UUID> settlements() {
        return Set.copyOf(bySettlement.keySet());
    }

    /**
     * Forgets entries not seen for more than {@code staleTicks} whose guard is not loaded; the boundary is kept.
     * Returns how many went.
     */
    public int prune(long now, long staleTicks, Predicate<UUID> loaded) {
        return prune(now, staleTicks, loaded, e -> false);
    }

    /** As {@link #prune(long, long, Predicate)}, but an entry for which {@code holdsPlace} is true (an existing post or route) is kept. */
    public int prune(long now, long staleTicks, Predicate<UUID> loaded, Predicate<RosterEntry> holdsPlace) {
        int gone = 0;
        for (RosterEntry e : List.copyOf(entries.values())) {
            if (now - e.lastSeen() > staleTicks && !loaded.test(e.guard()) && !holdsPlace.test(e) && remove(e.guard())) gone++;
        }
        return gone;
    }

    private void index(RosterEntry e) {
        e.settlement().ifPresent(s -> bySettlement.computeIfAbsent(s, k -> new LinkedHashSet<>()).add(e.guard()));
        e.owner().ifPresent(o -> byOwner.computeIfAbsent(o, k -> new LinkedHashSet<>()).add(e.guard()));
    }

    private void unindex(RosterEntry e) {
        e.settlement().ifPresent(s -> drop(bySettlement, s, e.guard()));
        e.owner().ifPresent(o -> drop(byOwner, o, e.guard()));
    }

    private static void drop(Map<UUID, Set<UUID>> index, UUID key, UUID guard) {
        Set<UUID> ids = index.get(key);
        if (ids == null) return;
        ids.remove(guard);
        if (ids.isEmpty()) index.remove(key);
    }
}
