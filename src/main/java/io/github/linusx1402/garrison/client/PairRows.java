package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.PersonalRow;
import io.github.linusx1402.garrison.network.RideInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Turns a list of guards into list rows: a guard alone is one {@link Row.Single}, two guards that share a camel are one
 * {@link Row.Pair} with the one in front first. The pair stands where its first member stands in the list. A guard whose
 * partner is not in the list (hidden by the section, not loaded, not sent) stays a single row. No client classes, so
 * it runs headless.
 */
public final class PairRows {
    private PairRows() {}

    public sealed interface Row<T> {
        /** The row's guards, front first. */
        List<T> members();

        record Single<T>(T guard) implements Row<T> {
            @Override
            public List<T> members() {
                return List.of(guard);
            }
        }

        record Pair<T>(T front, T back) implements Row<T> {
            @Override
            public List<T> members() {
                return List.of(front, back);
            }
        }
    }

    /**
     * The generic grouping. {@code id}: a key that tells guards apart; {@code partner}: the key of the other guard on the same
     * camel, if any; {@code isFront}: this guard sits in front. Two guards pair only when each names the other.
     */
    public static <T, K> List<Row<T>> group(List<T> guards, Function<T, K> id, Function<T, Optional<K>> partner, Predicate<T> isFront) {
        Map<K, T> byId = new HashMap<>();
        for (T g : guards) byId.putIfAbsent(id.apply(g), g);
        List<Row<T>> out = new ArrayList<>();
        Set<K> used = new HashSet<>();
        for (T g : guards) {
            K key = id.apply(g);
            if (used.contains(key)) continue;
            Optional<K> pk = partner.apply(g);
            T other = pk.map(byId::get).orElse(null);
            boolean mutual = other != null && !Objects.equals(pk.get(), key) && partner.apply(other).map(key::equals).orElse(false)
                    && !used.contains(id.apply(other));
            used.add(key);
            if (!mutual) {
                out.add(new Row.Single<>(g));
                continue;
            }
            used.add(id.apply(other));
            // The flag is this guard's own; when it says nothing useful (both or neither in front) the list order decides.
            boolean gFront = isFront.test(g);
            boolean oFront = isFront.test(other);
            out.add(oFront && !gFront ? new Row.Pair<>(other, g) : new Row.Pair<>(g, other));
        }
        return out;
    }

    /** The desk's guards, paired by the ride the server sent with each. */
    public static List<Row<GuardEntry>> group(List<GuardEntry> guards) {
        return group(guards, GuardEntry::entityId,
                g -> g.status().ride().flatMap(RideInfo::partner).map(p -> p.entityId()),
                g -> g.status().ride().map(RideInfo::front).orElse(false));
    }

    /** The Personal Guards screen's guards, paired by the partner's UUID. */
    public static List<Row<PersonalRow>> groupPersonal(List<PersonalRow> rows) {
        return group(rows, PersonalRow::guard, PersonalRow::partner, r -> r.ride().map(RideInfo::front).orElse(false));
    }
}
