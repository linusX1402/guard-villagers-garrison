package io.github.linusx1402.garrison.data;

import io.github.linusx1402.garrison.model.GuardNumber;
import io.github.linusx1402.garrison.model.Names;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Fixed numbers that tell guards with the same shown name apart: "Ulf #1", "Ulf #2". A guard gets one when another guard of
 * its group (its settlement; for a personal guard its owner) has the same name, or when it has no name. The guard that was
 * there first gets the lowest free number, normally 1, then the new one the next. A number never moves to another guard: it
 * stays while the guard keeps its name and group, also when the other guard is gone, and only then becomes free again.
 * Names are compared like {@link Names#folded}. Pure: no server, unit-testable; fed by {@link Roster}.
 */
public final class GuardNumbers {
    /** A guard that a player called "Guard" looks like one without a name, so both share one numbering. */
    private static final String DEFAULT_NAME = "guard";

    private record Key(UUID group, String name) {}

    /** {@code raw} is the name the key was made from: an unchanged guard costs no folding. */
    private record Seat(Key key, String raw, int number) {}

    private final Map<UUID, Seat> seats = new LinkedHashMap<>();
    private final Map<Key, Set<UUID>> byKey = new LinkedHashMap<>();

    /** The guard's number, 0 when it has none. */
    public int number(UUID guard) {
        Seat seat = seats.get(guard);
        return seat == null ? 0 : seat.number();
    }

    /** The guard as it is now. {@code group} null: it belongs to nobody and has no number. True when any number changed. */
    public boolean put(UUID guard, @Nullable UUID group, String name) {
        if (group == null) return remove(guard);
        Seat before = seats.get(guard);
        if (before != null && before.key().group().equals(group) && before.raw().equals(name)) return false;
        Key key = key(group, name);
        if (before != null && before.key().equals(key)) {
            seats.put(guard, new Seat(key, name, before.number()));
            return false;
        }
        boolean changed = remove(guard);
        Set<UUID> peers = byKey.computeIfAbsent(key, k -> new LinkedHashSet<>());
        boolean needed = key.name().isEmpty() || !peers.isEmpty();
        if (needed) for (UUID peer : peers) numberNow(peer);
        peers.add(guard);
        seats.put(guard, new Seat(key, name, 0));
        if (needed) numberNow(guard);
        return changed || needed;
    }

    /** The guard is gone or belongs to nobody; its number is free again. True when it had one. */
    public boolean remove(UUID guard) {
        Seat seat = seats.remove(guard);
        if (seat == null) return false;
        Set<UUID> peers = byKey.get(seat.key());
        peers.remove(guard);
        if (peers.isEmpty()) byKey.remove(seat.key());
        return seat.number() > 0;
    }

    /**
     * Puts back a saved number before any other guard is numbered. Ignored when a guard of the same name and group has that
     * number already (damaged data); the guard then gets a new one through {@link #put}.
     */
    void restore(UUID guard, UUID group, String name, int number) {
        Key key = key(group, name);
        if (number < 1 || seats.containsKey(guard) || taken(key).contains(number)) return;
        byKey.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(guard);
        seats.put(guard, new Seat(key, name, number));
    }

    /** Every guard that has a number, for saving. */
    public List<GuardNumber> saved() {
        List<GuardNumber> out = new ArrayList<>();
        seats.forEach((guard, seat) -> {
            if (seat.number() > 0) out.add(new GuardNumber(guard, seat.number()));
        });
        return out;
    }

    private void numberNow(UUID guard) {
        Seat seat = seats.get(guard);
        if (seat.number() > 0) return;
        Set<Integer> taken = taken(seat.key());
        int n = 1;
        while (taken.contains(n)) n++;
        seats.put(guard, new Seat(seat.key(), seat.raw(), n));
    }

    private Set<Integer> taken(Key key) {
        Set<Integer> out = new HashSet<>();
        for (UUID id : byKey.getOrDefault(key, Set.of())) if (seats.get(id).number() > 0) out.add(seats.get(id).number());
        return out;
    }

    private static Key key(UUID group, String name) {
        String folded = Names.folded(name);
        return new Key(group, folded.equals(DEFAULT_NAME) ? "" : folded);
    }
}
