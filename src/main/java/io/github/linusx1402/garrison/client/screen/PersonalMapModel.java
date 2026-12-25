package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CampRoutes;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.CampSummary;
import io.github.linusx1402.garrison.network.PersonalRow;
import io.github.linusx1402.garrison.network.PersonalView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;

/**
 * What the Personal Guards map shows, worked out from the newest {@link PersonalView} (M4-S5). Pure: no drawing, no
 * client classes. The map shows the player's own dimension: the camp becomes one synthetic territory (its area and posts)
 * only when it is in that dimension, guards become markers only when they are loaded and in that dimension. Everything
 * else is left out (a camp in another dimension is reported in {@link Result#campElsewhere()} for a note under the map).
 */
public final class PersonalMapModel {
    /** Id of the synthetic territory and its area: the camp has no territory of its own. */
    public static final UUID CAMP_ID = new UUID(0x6761727269736f6eL, 0x63616d70L);
    /** Most guard markers drawn (the view lists at most this many personal guards anyway). */
    public static final int MAX_MARKERS = 256;
    /** Without a camp the map is centred on this grid, so the picture does not restart while the player walks about. */
    static final int SNAP = 32;

    /** The camp routes with their shown names ("Camp route n" when unnamed). */
    private static List<PatrolRoute> shownRoutes(List<PatrolRoute> routes) {
        List<PatrolRoute> out = new ArrayList<>();
        for (int i = 0; i < routes.size(); i++) {
            PatrolRoute r = routes.get(i);
            out.add(new PatrolRoute(r.id(), CampRoutes.shown(r.name(), i), r.points(), r.join()));
        }
        return out;
    }

    private PersonalMapModel() {}

    /** One loaded personal guard in the map's dimension: {@code number} is its place in the list (for unnamed guards). */
    public record GuardMarker(UUID guard, int number, double x, double z, PersonalRow row) {}

    /**
     * @param camp the camp as a territory when it is in the player's dimension, else empty
     * @param campElsewhere the camp's position when it is in another dimension
     * @param centreX where the map is centred (the camp centre, else the player's spot snapped to a grid)
     * @param playerX the player's position
     */
    public record Result(Optional<Territory> camp, Optional<CampSummary> campSummary, Optional<GlobalPos> campElsewhere,
                         List<GuardMarker> guards, int centreX, int centreZ, int playerX, int playerZ) {}

    public static Result of(PersonalView view, String campName) {
        GlobalPos player = view.playerPos();
        Optional<Territory> camp = Optional.empty();
        Optional<GlobalPos> elsewhere = Optional.empty();
        Optional<CampSummary> here = Optional.empty();
        if (view.camp().isPresent()) {
            CampSummary c = view.camp().get();
            if (c.centre().dimension().equals(player.dimension())) {
                here = Optional.of(c);
                camp = Optional.of(new Territory(CAMP_ID, campName, CAMP_ID, CAMP_ID, List.of(new AreaEntry(CAMP_ID, c.area(), campName)), c.posts(), shownRoutes(c.routes())));
            } else {
                elsewhere = Optional.of(c.centre());
            }
        }
        List<GuardMarker> guards = new ArrayList<>();
        List<PersonalRow> rows = view.personal();
        for (int i = 0; i < rows.size() && guards.size() < MAX_MARKERS; i++) {
            PersonalRow r = rows.get(i);
            if (!r.loaded() || !r.lastPos().dimension().equals(player.dimension())) continue;
            var p = r.lastPos().pos();
            guards.add(new GuardMarker(r.guard(), i + 1, p.getX() + 0.5, p.getZ() + 0.5, r));
        }
        int cx;
        int cz;
        if (here.isPresent()) {
            cx = here.get().centre().pos().getX();
            cz = here.get().centre().pos().getZ();
        } else {
            cx = snap(player.pos().getX());
            cz = snap(player.pos().getZ());
        }
        return new Result(camp, here, elsewhere, List.copyOf(guards), cx, cz, player.pos().getX(), player.pos().getZ());
    }

    /** The middle of the {@link #SNAP} cell holding the coordinate. */
    public static int snap(int v) {
        return Math.floorDiv(v, SNAP) * SNAP + SNAP / 2;
    }
}
