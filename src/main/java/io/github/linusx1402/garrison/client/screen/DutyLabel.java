package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.orders.DisplayNames;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Territory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import io.github.linusx1402.garrison.network.PersonalRows;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;

/**
 * What a guard's duty is called on screen, worked out from facts only (no Minecraft UI classes): the exact post or route
 * ("Post: Gate", "Route: Wall walk"), the territory for an area guard, the camp area or camp post. A name that cannot be
 * found leaves {@code name} empty, and the screen falls back to the role's own name.
 */
public final class DutyLabel {
    public enum Kind { NONE, AREA, POST, ROUTE, CAMP_AREA, CAMP_POST, CAMP_ROUTE }

    /** {@code name} is the post, route or territory name; empty when it is not known (or the kind has none). */
    public record Label(Kind kind, String name) {
        public static final Label NONE = new Label(Kind.NONE, "");

        public boolean named() {
            return !name.isEmpty();
        }

        /** True when the territory is already part of the text (an area guard: "Area: Eastwatch"), or there is none (camp). */
        public boolean coversTerritory() {
            return kind == Kind.AREA || kind == Kind.CAMP_AREA || kind == Kind.CAMP_POST || kind == Kind.CAMP_ROUTE;
        }
    }

    /** A stored home as the viewer sees it: {@code distance} (horizontal blocks) is -1 when it lies in another dimension. */
    public record Home(BlockPos pos, int distance, Identifier dimension) {
        public static Optional<Home> of(Optional<GlobalPos> home, GlobalPos viewer) {
            return home.map(h -> {
                boolean same = h.dimension().equals(viewer.dimension());
                int distance = same ? PersonalRows.horizontal(h.pos().getX() - viewer.pos().getX(), h.pos().getZ() - viewer.pos().getZ()) : -1;
                return new Home(h.pos(), distance, h.dimension().identifier());
            });
        }
    }

    private DutyLabel() {}

    /**
     * @param post          the post it holds (a territory post or a camp post)
     * @param route         the route it was assigned; empty with PATROL means the territory's first one
     * @param territory     its territory when the screen has it
     * @param campPosts     the viewer's camp posts when the screen has them
     * @param territoryName a fallback for an area guard's territory when {@code territory} is not at hand
     */
    public static Label of(GuardRole role, Optional<UUID> post, Optional<UUID> route, Optional<Territory> territory,
                           List<Post> campPosts, String territoryName) {
        return switch (role) {
            case AREA -> new Label(Kind.AREA, territory.map(Territory::name).orElse(territoryName));
            case POST -> new Label(Kind.POST, post.flatMap(id -> territory.flatMap(t -> postName(t.posts(), id))).orElse(territoryName));
            case PATROL -> new Label(Kind.ROUTE, territory.flatMap(t -> t.walkedRoute(route).map(r -> routeName(t, r))).orElse(territoryName));
            case CAMP -> new Label(Kind.CAMP_AREA, "");
            case CAMP_POST -> new Label(Kind.CAMP_POST, post.flatMap(id -> postName(campPosts, id)).orElse(territoryName));
            case CAMP_ROUTE -> new Label(Kind.CAMP_ROUTE, territoryName);
            default -> Label.NONE;
        };
    }

    private static Optional<String> postName(List<Post> posts, UUID id) {
        for (int i = 0; i < posts.size(); i++) {
            if (posts.get(i).id().equals(id)) return Optional.of(DisplayNames.post(posts.get(i).name(), i));
        }
        return Optional.empty();
    }

    private static String routeName(Territory t, PatrolRoute route) {
        List<PatrolRoute> routes = t.routes();
        for (int i = 0; i < routes.size(); i++) {
            if (routes.get(i).id().equals(route.id())) return DisplayNames.route(route.name(), i);
        }
        return "";
    }
}
