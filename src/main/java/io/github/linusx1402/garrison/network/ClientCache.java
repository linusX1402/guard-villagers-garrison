package io.github.linusx1402.garrison.network;

import java.util.Optional;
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
    }
}
