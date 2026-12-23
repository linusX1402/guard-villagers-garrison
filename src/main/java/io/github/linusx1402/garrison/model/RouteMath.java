package io.github.linusx1402.garrison.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Pure list maths for patrol routes. A route is a list of points plus an optional join index J: the last point
 * links back to point J and the guard retraces the points before it. Without a join the route is a closed loop.
 */
public final class RouteMath {
    /** A point list together with the join index that goes with it. */
    public record Result<T>(List<T> points, Optional<Integer> join) {
        public Result {
            points = List.copyOf(points);
        }
    }

    /**
     * The indexes a guard visits in one round: 0..n-1, then {@code min(join, n-2)} down to 1, then it starts over
     * at 0. No join, or a join at 0, is a closed loop.
     */
    public static int[] cycle(int n, Optional<Integer> join) {
        if (n <= 0) return new int[0];
        int back = join.isPresent() ? Math.min(Math.max(join.get(), 0), n - 2) : 0;
        int extra = Math.max(0, back);
        int[] steps = new int[n + extra];
        for (int i = 0; i < n; i++) steps[i] = i;
        for (int k = 0; k < extra; k++) steps[n + k] = back - k;
        return steps;
    }

    /** Inserts the item after index {@code after} (-1 = in front); the join follows its point. */
    public static <T> Result<T> insertAfter(List<T> points, Optional<Integer> join, int after, T item) {
        int at = Math.max(0, Math.min(points.size(), after + 1));
        List<T> next = new ArrayList<>(points);
        next.add(at, item);
        return new Result<>(next, join.map(j -> j >= at ? j + 1 : j));
    }

    /**
     * Removes the point at {@code index}. Other joins follow their point. A join that is removed from the middle
     * is replaced by a new copy at the end, which becomes the join; a join that was the last point is just removed
     * and the new last point becomes the join. Fewer than two points left leaves no join.
     */
    public static <T> Result<T> remove(List<T> points, Optional<Integer> join, int index) {
        if (index < 0 || index >= points.size()) return new Result<>(points, join);
        List<T> next = new ArrayList<>(points);
        T removed = next.remove(index);
        Optional<Integer> nextJoin = join;
        if (join.isPresent()) {
            int j = join.get();
            if (j == index) {
                if (index != points.size() - 1) next.add(removed);
                nextJoin = Optional.of(next.size() - 1);
            } else if (j > index) {
                nextJoin = Optional.of(j - 1);
            }
        }
        if (next.size() < 2) nextJoin = Optional.empty();
        return new Result<>(next, nextJoin);
    }

    /** Links the last point back to {@code index}; ignored when out of range. */
    public static <T> Result<T> finish(List<T> points, Optional<Integer> join, int index) {
        if (index < 0 || index >= points.size()) return new Result<>(points, join);
        return new Result<>(points, Optional.of(index));
    }

    private RouteMath() {}
}
