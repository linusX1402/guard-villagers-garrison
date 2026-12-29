package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardRole;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Pure helpers of the Personal Guards screen: the state label of a row from the facts the server sent, the row order and
 * the horizontal distance. No Minecraft classes, so unit tests cover them.
 */
public final class PersonalRows {
    private PersonalRows() {}

    /** What a row says a guard is doing; the lang key is {@code screen.guardvillagersgarrison.personal.state.<key>}. */
    public enum State {
        /** Not loaded and it was following someone when last seen. */
        FOLLOWING_UNLOADED,
        NOT_LOADED,
        STUCK,
        FOLLOWING,
        /** Its leader (the viewer) is in another level, so it waits. */
        HOLDING,
        CAMP,
        /** A territory duty: area, post or patrol. */
        DUTY,
        /** Waiting where it stands. */
        WAITING,
        IDLE;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The state label from facts: loaded or not first, then stuck, following, holding, the camp, any other duty, stay. */
    public static State stateOf(boolean loaded, FollowState follow, boolean savedFollowing, boolean stuck, GuardRole role) {
        if (!loaded) return savedFollowing ? State.FOLLOWING_UNLOADED : State.NOT_LOADED;
        if (stuck) return State.STUCK;
        if (follow == FollowState.HOLDING_FOR_YOU) return State.HOLDING;
        if (follow == FollowState.FOLLOWING_YOU || follow == FollowState.FOLLOWING_OTHER) return State.FOLLOWING;
        return switch (role) {
            case CAMP, CAMP_POST, CAMP_ROUTE -> State.CAMP;
            case AREA, POST, PATROL -> State.DUTY;
            case STAY -> State.WAITING;
            default -> State.IDLE;
        };
    }

    public static State stateOf(PersonalRow row) {
        return stateOf(row.loaded(), row.follow(), row.savedFollowing(), row.stuck(), row.role());
    }

    /** Loaded guards first, then by name (case-insensitive), then by UUID: stable between two views. */
    public static final Comparator<PersonalRow> ORDER = Comparator.comparing((PersonalRow r) -> !r.loaded())
            .thenComparing(r -> r.name().toLowerCase(Locale.ROOT))
            .thenComparing(PersonalRow::guard);

    /** The open settlement page stays open only while the settlement still has guards of the viewer: else null (the main list). */
    public static UUID stillOpen(List<SettlementTally> tallies, UUID open) {
        if (open == null) return null;
        for (SettlementTally t : tallies) if (t.id().equals(open) && t.count() > 0) return open;
        return null;
    }

    /** The rows of one settlement, in the order of {@code rows}. */
    public static List<PersonalRow> inSettlement(List<PersonalRow> rows, UUID settlement) {
        List<PersonalRow> out = new ArrayList<>();
        for (PersonalRow r : rows) if (r.settlementId().filter(settlement::equals).isPresent()) out.add(r);
        return out;
    }

    /** Horizontal distance in whole blocks (rounded), the base of the row's distance. */
    public static int horizontal(double dx, double dz) {
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz));
    }

    /** Settlements by name (case-insensitive), then by id: stable between two views. */
    public static final Comparator<SettlementTally> TALLY_ORDER = Comparator
            .comparing((SettlementTally t) -> t.name().toLowerCase(Locale.ROOT)).thenComparing(SettlementTally::id);

    /**
     * Groups settlement guards by the settlement's id (not its name: two settlements may share one), sorted by
     * {@link #TALLY_ORDER}, at most {@link NetLimits#SETTLEMENT_TALLIES}. Rows without an id are skipped. {@code nearest} counts only
     * rows with a distance (same dimension as the viewer).
     */
    public static List<SettlementTally> tally(List<PersonalRow> rows) {
        record Acc(String name, int[] n) {}
        Map<UUID, Acc> by = new LinkedHashMap<>();
        for (PersonalRow r : rows) {
            if (r.settlementId().isEmpty()) continue;
            Acc a = by.computeIfAbsent(r.settlementId().get(), k -> new Acc(r.settlementName(), new int[] {0, 0, -1}));
            a.n[0]++;
            if (r.loaded()) a.n[1]++;
            if (r.distance() >= 0 && (a.n[2] < 0 || r.distance() < a.n[2])) a.n[2] = r.distance();
        }
        List<SettlementTally> out = new ArrayList<>();
        by.forEach((id, a) -> out.add(new SettlementTally(id, a.name, a.n[0], a.n[1], a.n[2])));
        out.sort(TALLY_ORDER);
        return out.size() > NetLimits.SETTLEMENT_TALLIES ? new ArrayList<>(out.subList(0, NetLimits.SETTLEMENT_TALLIES)) : out;
    }
}
