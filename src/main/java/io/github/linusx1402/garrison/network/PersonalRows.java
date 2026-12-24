package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardRole;
import java.util.Comparator;
import java.util.Locale;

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

    /** Horizontal distance in whole blocks (rounded), the base of the row's distance. */
    public static int horizontal(double dx, double dz) {
        return (int) Math.round(Math.sqrt(dx * dx + dz * dz));
    }
}
