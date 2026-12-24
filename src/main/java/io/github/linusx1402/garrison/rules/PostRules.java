package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.model.GuardRole;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * One guard per post, and who is assigned where. Pure: the claims come in from the live duty of loaded guards and the
 * saved roster of unloaded ones (see {@code command.PostHolders}). Areas and routes take any number of guards.
 */
public final class PostRules {
    private PostRules() {}

    /** What one guard is assigned to. {@code route} is the route it really walks (the first one when it has none of its own). */
    public record Claim(UUID guard, GuardRole role, Optional<UUID> territory, Optional<UUID> post, Optional<UUID> route) {
        /** Only a post role holds a post; a leftover post id with another role does not. */
        public boolean holds(UUID postId) {
            return (role == GuardRole.POST || role == GuardRole.CAMP_POST) && post.filter(postId::equals).isPresent();
        }
    }

    /**
     * The first guard other than {@code except} that holds the post. The guard being assigned is no obstacle to itself;
     * older worlds may have two holders, and both stay.
     */
    public static Optional<UUID> holder(Collection<Claim> claims, UUID postId, @Nullable UUID except) {
        for (Claim c : claims) if (!c.guard().equals(except) && c.holds(postId)) return Optional.of(c.guard());
        return Optional.empty();
    }

    /**
     * The guards per shape: post guards under their post, patrols under their route, area guards under the territory (a
     * guard guards all areas of a territory). Camp area guards have no territory and are counted under {@code campId}.
     */
    public static Map<UUID, List<UUID>> tally(Collection<Claim> claims, @Nullable UUID campId) {
        Map<UUID, List<UUID>> out = new LinkedHashMap<>();
        Function<UUID, List<UUID>> at = shape -> out.computeIfAbsent(shape, k -> new ArrayList<>());
        for (Claim c : claims) {
            switch (c.role()) {
                case POST, CAMP_POST -> c.post().ifPresent(p -> at.apply(p).add(c.guard()));
                case PATROL, CAMP_ROUTE -> c.route().ifPresent(r -> at.apply(r).add(c.guard()));
                case AREA -> c.territory().ifPresent(t -> at.apply(t).add(c.guard()));
                case CAMP -> {
                    if (campId != null) at.apply(campId).add(c.guard());
                }
                default -> {}
            }
        }
        return out;
    }
}
