package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.Assigned;
import io.github.linusx1402.garrison.network.GuardFocus;
import io.github.linusx1402.garrison.rules.CommandPolicy;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** What a use-key click means while a guard is selected with the scroll. Pure: the caller sends the order or shows the text. */
public final class GuardClicks {
    private GuardClicks() {}

    public enum Place { NONE, POST, ROUTE, AREA }

    /**
     * The place the crosshair means.
     *
     * @param id     post or route id; the territory or camp id for an area (a guard guards all of them)
     * @param name   its shown name; the territory's name for an area
     * @param guards how many guards serve there, the selected one included
     * @param holder the guard that keeps the selected one off a post, else empty
     * @param usable false for a route that is too short to walk
     */
    public record Target(Place place, @Nullable UUID id, String name, int guards, String holder, boolean usable) {
        public static final Target NONE = new Target(Place.NONE, null, "", 0, "", false);
    }

    public enum Kind {
        /** Nothing is aimed at: back to the drawing mode. */
        EXIT,
        /** The guard is not loaded here, so it takes no order. */
        NOT_LOADED,
        /** The player may not give this guard that order. */
        DENIED,
        MOVE_HOME,
        /** A block without a place, and the scroll has no territory or camp selected here. */
        NO_PLACES,
        /** A block without a place. */
        NOTHING,
        ASSIGN_POST,
        POST_TAKEN,
        ASSIGN_ROUTE,
        ROUTE_SHORT,
        ASSIGN_AREA;

        /** The click gives the guard a duty. */
        public boolean assigns() {
            return this == ASSIGN_POST || this == ASSIGN_ROUTE || this == ASSIGN_AREA;
        }
    }

    /** Turns what is aimed at (posts and route points before areas, see {@link Removal#find}) into a place for {@code guard}. */
    public static Target target(@Nullable Removal aimed, Territory territory, List<Assigned> assigned, GuardFocus guard) {
        return switch (aimed) {
            case null -> Target.NONE;
            case Removal.OfPost p -> {
                Optional<Assigned> at = Assigned.at(assigned, p.post().id());
                boolean own = guard.assignment().post().equals(Optional.of(p.post().id()));
                yield new Target(Place.POST, p.post().id(), DisplayNames.post(p.post().name(), territory.posts().indexOf(p.post())),
                        at.map(Assigned::count).orElse(0), own ? "" : at.map(Assigned::holder).orElse(""), true);
            }
            case Removal.OfPatrolPoint p -> route(p.route(), territory, assigned);
            case Removal.OfRoute r -> route(r.route(), territory, assigned);
            case Removal.OfArea a -> new Target(Place.AREA, territory.id(), territory.name(),
                    Assigned.at(assigned, territory.id()).map(Assigned::count).orElse(0), "", true);
        };
    }

    private static Target route(UUID id, Territory territory, List<Assigned> assigned) {
        for (int i = 0; i < territory.routes().size(); i++) {
            PatrolRoute route = territory.routes().get(i);
            if (!route.id().equals(id)) continue;
            return new Target(Place.ROUTE, id, DisplayNames.route(route.name(), i),
                    Assigned.at(assigned, id).map(Assigned::count).orElse(0), "", route.points().size() >= 2);
        }
        return Target.NONE;
    }

    /**
     * @param aimedBlock a block is aimed at (else the air)
     * @param loaded     the guard is loaded in the player's level
     * @param places     the scroll draws a territory or camp here
     * @param camp       that is the player's camp
     * @param allowed    the orders the player may give the guard, one bit per {@link CommandPolicy.Order}
     */
    public static Kind decide(boolean sneaking, boolean aimedBlock, boolean loaded, boolean places, boolean camp, int allowed, Target target) {
        if (!aimedBlock) return Kind.EXIT;
        if (!loaded) return Kind.NOT_LOADED;
        if (sneaking) return CommandPolicy.Order.HOME.in(allowed) ? Kind.MOVE_HOME : Kind.DENIED;
        if (!places) return Kind.NO_PLACES;
        if (target.place() == Place.NONE) return Kind.NOTHING;
        if (!(camp ? CommandPolicy.Order.CAMP : CommandPolicy.Order.ASSIGN).in(allowed)) return Kind.DENIED;
        return switch (target.place()) {
            case POST -> target.holder().isEmpty() ? Kind.ASSIGN_POST : Kind.POST_TAKEN;
            case ROUTE -> target.usable() ? Kind.ASSIGN_ROUTE : Kind.ROUTE_SHORT;
            default -> Kind.ASSIGN_AREA;
        };
    }

    /** The guard walks to a territory or camp zone, so its home only counts while it is off duty. */
    public static boolean homeIsSpare(GuardRole role) {
        return switch (role) {
            case AREA, POST, PATROL, CAMP, CAMP_POST, CAMP_ROUTE -> true;
            case UNASSIGNED, HOME, STAY -> false;
        };
    }
}
