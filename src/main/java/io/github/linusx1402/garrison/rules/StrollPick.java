package io.github.linusx1402.garrison.rules;

import java.util.List;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/** Picks a stroll target for a mounted guard: the first candidate a horse can stand on, or none. */
public final class StrollPick {
    private StrollPick() {}

    public static <T> @Nullable T pick(List<T> candidates, Predicate<T> rideable) {
        for (T candidate : candidates) {
            if (rideable.test(candidate)) return candidate;
        }
        return null;
    }
}
