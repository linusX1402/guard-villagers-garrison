package io.github.linusx1402.garrison.network;

/**
 * What the client does with server messages. Register one with {@link ClientHooks#addListener}; every method
 * has an empty default. Methods run on the client main thread, after the matching {@link ClientCache} entry is set.
 */
public interface ClientListener {
    /** @param open true when the player just used the board: open the screen. False: refresh an open one. */
    default void onBoardView(BoardViewPayload view, boolean open) {}

    /** The board the player used or placed asks: join the nearby settlement or found a new one. */
    default void onBoardPrompt(BoardPromptPayload prompt) {}

    /** The settlement of the board at {@code closed.board()} was dissolved: close its screen. */
    default void onBoardClosed(BoardClosedPayload closed) {}

    /** @param open true after sneak + right-click on a guard: open the orders screen. */
    default void onGuardOrdersView(GuardOrdersViewPayload view) {}

    /** The orders scroll state changed (it may be empty: stop drawing). */
    default void onOrdersTerritory(OrdersTerritoryPayload state) {}

    /** The viewer's Personal Guards view: a reply to the key press that opens the screen, a live refresh, or the push after an action. */
    default void onPersonalView(PersonalViewPayload view) {}

    /** The guard selected with the scroll changed, or the selection ended (empty). */
    default void onGuardFocus(GuardFocusViewPayload view) {}

    /** Other guards follow the viewer now. */
    default void onFollowers(FollowersPayload followers) {}

    /** The player walked into a settlement. */
    default void onSettlementBanner(SettlementBannerPayload banner) {}

    /** The cells that keep a horse from a duty (an empty list clears the highlight of that shape). */
    default void onRideBlockers(RideBlockersPayload payload) {}

    /** The outcome of the last action; show {@code result.message()} when {@code !result.success()}. */
    default void onActionResult(ActionResultPayload result) {}
}
