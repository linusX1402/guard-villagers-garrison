package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.GuardStatus;
import io.github.linusx1402.garrison.network.RosterRow;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Which guards serve which marked place, for the Territories page: the members of the board's settlement (loaded or
 * from the roster), who is at a post, on a route or in the areas, and who the picker offers. Pure lists, no drawing.
 */
final class PlaceGuards {
    private PlaceGuards() {}

    enum Kind { POST, ROUTE, AREAS }

    /** A marked place a guard can be sent to: {@code shape} is the post id, the route id, or the territory id for its areas. */
    record Target(UUID territory, Kind kind, UUID shape) {}

    /**
     * One member of the settlement. {@code entityId} is -1 when it is not loaded: no order can name it. {@code mayAssign}
     * is the Assign bit of the viewer for a loaded guard (the server checks again).
     */
    record Member(UUID key, int entityId, String name, int number, GuardRole role, Optional<UUID> territory, Optional<UUID> post,
                  Optional<UUID> route, boolean mayAssign) {
        boolean loaded() {
            return entityId >= 0;
        }

        boolean noDuty() {
            return role == GuardRole.UNASSIGNED || role == GuardRole.HOME || role == GuardRole.STAY;
        }
    }

    /**
     * The loaded guards that belong to the settlement with this name, then the roster rows that are not loaded.
     * @deprecated two settlements can share a name; use {@link #members(List, List, UUID)}
     */
    @Deprecated
    static List<Member> members(List<GuardEntry> guards, List<RosterRow> unloaded, String settlementName) {
        return members(guards, unloaded, st -> !st.ownership().settlementName().isEmpty() && st.ownership().settlementName().equals(settlementName));
    }

    /** The loaded guards that are members of the settlement {@code settlementId}, then the roster rows that are not loaded. */
    static List<Member> members(List<GuardEntry> guards, List<RosterRow> unloaded, UUID settlementId) {
        return members(guards, unloaded, st -> st.ownership().settlementId().filter(settlementId::equals).isPresent());
    }

    private static List<Member> members(List<GuardEntry> guards, List<RosterRow> unloaded, java.util.function.Predicate<GuardStatus> belongs) {
        List<Member> out = new ArrayList<>();
        for (GuardEntry g : guards) {
            GuardStatus st = g.status();
            if (!belongs.test(st)) continue;
            out.add(new Member(st.guard(), g.entityId(), g.name(), st.assignment().number(), g.role(), g.territoryId(),
                    st.assignment().post(), st.assignment().route().or(g::routeId), Order.ASSIGN.in(st.orders())));
        }
        for (RosterRow r : unloaded) {
            out.add(new Member(r.guard(), -1, r.name(), r.assignment().number(), r.role(), r.territory(), r.assignment().post(),
                    r.assignment().route(), false));
        }
        return out;
    }

    /** True when the guard is assigned to the place. A patrol without a usable route of its own counts for the first route. */
    static boolean at(Member m, Territory t, Target target) {
        return switch (target.kind()) {
            case POST -> m.role() == GuardRole.POST && m.post().filter(target.shape()::equals).isPresent();
            case ROUTE -> m.role() == GuardRole.PATROL && m.territory().filter(t.id()::equals).isPresent()
                    && t.walkedRoute(m.route()).filter(r -> r.id().equals(target.shape())).isPresent();
            case AREAS -> m.role() == GuardRole.AREA && m.territory().filter(t.id()::equals).isPresent();
        };
    }

    /** The members at the place, by name and number. */
    static List<Member> at(List<Member> members, Territory t, Target target) {
        return members.stream().filter(m -> at(m, t, target)).sorted(ORDER).toList();
    }

    /**
     * Who the picker lists: everyone who is not at the place already. Loaded guards the viewer may assign come first and
     * are pickable; the others (not loaded) follow, greyed. Loaded guards without the Assign bit are left out.
     */
    static List<Member> candidates(List<Member> members, Territory t, Target target) {
        return members.stream().filter(m -> !at(m, t, target) && (!m.loaded() || m.mayAssign()))
                .sorted(Comparator.comparing((Member m) -> !m.loaded()).thenComparing(ORDER)).toList();
    }

    /** Whether the target still exists in the territory (a place can be removed while the page is open). */
    static boolean exists(Territory t, Target target) {
        if (!t.id().equals(target.territory())) return false;
        return switch (target.kind()) {
            case POST -> t.posts().stream().anyMatch(p -> p.id().equals(target.shape()));
            case ROUTE -> t.routes().stream().anyMatch(r -> r.id().equals(target.shape()));
            case AREAS -> !t.areas().isEmpty();
        };
    }

    private static final Comparator<Member> ORDER = Comparator
            .comparing((Member m) -> m.name().isEmpty() ? "guard" : m.name().toLowerCase(Locale.ROOT))
            .thenComparingInt(Member::number).thenComparing(Member::key).thenComparingInt(Member::entityId);
}
