package io.github.linusx1402.garrison.network;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * The newest snapshots the client has received. Plain Java: it loads no client class, so a dedicated server can
 * load it. Written on the client main thread; read by screens and the orders scroll renderer.
 */
public final class ClientCache {
    private static volatile @Nullable BoardViewPayload board;
    private static volatile @Nullable GuardOrdersViewPayload guardOrders;
    private static volatile OrdersTerritoryPayload orders = OrdersTerritoryPayload.EMPTY;
    private static volatile @Nullable PersonalViewPayload personal;
    private static volatile @Nullable ActionResultPayload lastResult;
    private static volatile Optional<GuardFocus> focus = Optional.empty();
    private static volatile Set<Integer> followers = Set.of();
    private static volatile Map<Integer, Integer> guardNumbers = Map.of();

    private ClientCache() {}

    public static Optional<BoardViewPayload> board() {
        return Optional.ofNullable(board);
    }

    public static Optional<GuardOrdersViewPayload> guardOrders() {
        return Optional.ofNullable(guardOrders);
    }

    public static OrdersTerritoryPayload orders() {
        return orders;
    }

    public static Optional<PersonalViewPayload> personal() {
        return Optional.ofNullable(personal);
    }

    public static Optional<ActionResultPayload> lastResult() {
        return Optional.ofNullable(lastResult);
    }

    /** The guard selected with the orders scroll, as the server last described it. */
    public static Optional<GuardFocus> focus() {
        return focus;
    }

    /** Entity ids of the loaded guards that follow the viewer now. */
    public static Set<Integer> followers() {
        return followers;
    }

    /** The fixed number of a guard near the scroll's holder, by entity id; 0 when it has none (or is not theirs to order). */
    public static int guardNumber(int entityId) {
        return guardNumbers.getOrDefault(entityId, 0);
    }

    static void set(GuardNumbersPayload value) {
        guardNumbers = value.numbers();
    }

    static void set(GuardFocusViewPayload value) {
        focus = value.focus();
    }

    static void set(FollowersPayload value) {
        followers = Set.copyOf(value.guards());
    }

    static void set(BoardViewPayload value) {
        board = value;
    }

    static void set(GuardOrdersViewPayload value) {
        guardOrders = value;
    }

    static void set(OrdersTerritoryPayload value) {
        orders = value;
    }

    static void set(PersonalViewPayload value) {
        personal = value;
    }

    static void set(ActionResultPayload value) {
        lastResult = value;
    }

    /** Called when the connection ends, so nothing leaks into the next world. */
    public static void clear() {
        board = null;
        guardOrders = null;
        orders = OrdersTerritoryPayload.EMPTY;
        lastResult = null;
        focus = Optional.empty();
        followers = Set.of();
        guardNumbers = Map.of();
    }
}
