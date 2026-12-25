package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.CampRoutes;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Territory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The name of the place a guard serves, as a screen shows it (empty when it has none or the place is gone). */
public final class PlaceNames {
    private PlaceNames() {}

    /** The camp whose post and route names {@code viewer} may see: only their own. Anyone else gets no camp, so no names. */
    public static Optional<Camp> campFor(java.util.function.Function<UUID, Optional<Camp>> camps, Optional<UUID> owner, UUID viewer) {
        return owner.filter(viewer::equals).flatMap(camps);
    }

    public static String of(GarrisonData data, Optional<Camp> camp, GuardDuty d) {
        return of(d.territoryId().flatMap(data::territory), camp, d.role(), d.postId(), d.routeId());
    }

    public static String of(GarrisonData data, Optional<Camp> camp, RosterEntry e) {
        return of(e.territory().flatMap(data::territory), camp, e.role(), e.post(), e.route());
    }

    /** Cut to {@link NetLimits#TEXT}. */
    public static String of(Optional<Territory> territory, Optional<Camp> camp, GuardRole role, Optional<UUID> post, Optional<UUID> route) {
        String name = switch (role) {
            case AREA -> territory.map(Territory::name).orElse("");
            case POST -> post.flatMap(id -> territory.flatMap(t -> postName(t.posts(), id))).orElse("");
            case PATROL -> territory.flatMap(t -> t.walkedRoute(route).map(r -> routeName(t.routes(), r))).orElse("");
            case CAMP_POST -> post.flatMap(id -> camp.flatMap(c -> postName(c.posts(), id))).orElse("");
            case CAMP_ROUTE -> route.flatMap(id -> camp.flatMap(c -> campRouteName(c.routes(), id))).orElse("");
            default -> "";
        };
        return name.length() <= NetLimits.TEXT ? name : name.substring(0, NetLimits.TEXT);
    }

    private static Optional<String> postName(List<Post> posts, UUID id) {
        for (int i = 0; i < posts.size(); i++) {
            if (posts.get(i).id().equals(id)) return Optional.of(Territory.shown(Territory.POST_PREFIX, posts.get(i).name(), i));
        }
        return Optional.empty();
    }

    private static String routeName(List<PatrolRoute> routes, PatrolRoute route) {
        for (int i = 0; i < routes.size(); i++) {
            if (routes.get(i).id().equals(route.id())) return Territory.shown(Territory.ROUTE_PREFIX, route.name(), i);
        }
        return "";
    }

    private static Optional<String> campRouteName(List<PatrolRoute> routes, UUID id) {
        for (int i = 0; i < routes.size(); i++) {
            if (routes.get(i).id().equals(id)) return Optional.of(CampRoutes.shown(routes.get(i).name(), i));
        }
        return Optional.empty();
    }
}
