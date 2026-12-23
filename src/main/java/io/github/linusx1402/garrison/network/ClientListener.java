package io.github.linusx1402.garrison.network;

/**
 * What the client does with server messages. Register one with {@link ClientHooks#addListener}; every method
 * has an empty default. Methods run on the client main thread, after the matching {@link ClientCache} entry is set.
 */
public interface ClientListener {
    /** @param open true when the player just used the board: open the screen. False: refresh an open one. */
    default void onBoardView(BoardViewPayload view, boolean open) {}

    /** @param open true after sneak + right-click on a guard: open the orders screen. */
    default void onGuardOrdersView(GuardOrdersViewPayload view, boolean open) {}

    /** The orders scroll state changed (it may be empty: stop drawing). */
    default void onOrdersTerritory(OrdersTerritoryPayload state) {}

    /** The outcome of the last action; show {@code result.message()} when {@code !result.success()}. */
    default void onActionResult(ActionResultPayload result) {}
}
