package io.github.linusx1402.garrison.network;

import java.util.Optional;
import org.jetbrains.annotations.Nullable;

/**
 * The newest snapshots the client has received. Plain Java: it loads no client class, so a dedicated server can
 * load it. Written on the client main thread; read by screens and the baton renderer.
 */
public final class ClientCache {
    private static volatile @Nullable BoardViewPayload board;
    private static volatile @Nullable GuardOrdersViewPayload guardOrders;
    private static volatile BatonTerritoryPayload baton = BatonTerritoryPayload.EMPTY;
    private static volatile @Nullable ActionResultPayload lastResult;

    private ClientCache() {}

    public static Optional<BoardViewPayload> board() {
        return Optional.ofNullable(board);
    }

    public static Optional<GuardOrdersViewPayload> guardOrders() {
        return Optional.ofNullable(guardOrders);
    }

    public static BatonTerritoryPayload baton() {
        return baton;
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

    static void set(BatonTerritoryPayload value) {
        baton = value;
    }

    static void set(ActionResultPayload value) {
        lastResult = value;
    }

    /** Called when the connection ends, so nothing leaks into the next world. */
    public static void clear() {
        board = null;
        guardOrders = null;
        baton = BatonTerritoryPayload.EMPTY;
        lastResult = null;
    }
}
