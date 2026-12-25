package io.github.linusx1402.garrison.rules;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Whether a roster entry still holds a post or route that exists (pure, for unit tests). Such an entry is never pruned: its
 * fixed number and its place stay until the post is gone or the guard is unassigned.
 */
public final class PlaceHolding {
    private PlaceHolding() {}

    /** True when the entry names a post that exists or a route that exists. A name for something gone holds nothing. */
    public static boolean holds(Optional<UUID> post, Optional<UUID> route, Predicate<UUID> postExists, Predicate<UUID> routeExists) {
        return post.filter(postExists).isPresent() || route.filter(routeExists).isPresent();
    }
}
