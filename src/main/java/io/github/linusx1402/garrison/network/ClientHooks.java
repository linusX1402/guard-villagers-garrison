package io.github.linusx1402.garrison.network;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The single client-side entry point of the network package. The S2C handlers store the payload in
 * {@link ClientCache} and call every registered {@link ClientListener}; screens (S10) and the orders scroll renderer
 * (S11) register a listener from their own client setup, so this package never changes for them.
 * Nothing here touches Minecraft client classes.
 */
public final class ClientHooks {
    private static final List<ClientListener> LISTENERS = new CopyOnWriteArrayList<>();

    private ClientHooks() {}

    public static void addListener(ClientListener listener) {
        LISTENERS.add(listener);
    }

    static void boardView(BoardViewPayload view) {
        ClientCache.set(view);
        LISTENERS.forEach(l -> l.onBoardView(view, view.open()));
    }

    static void boardClosed(BoardClosedPayload closed) {
        LISTENERS.forEach(l -> l.onBoardClosed(closed));
    }

    static void boardPrompt(BoardPromptPayload prompt) {
        LISTENERS.forEach(l -> l.onBoardPrompt(prompt));
    }

    static void guardOrdersView(GuardOrdersViewPayload view) {
        ClientCache.set(view);
        LISTENERS.forEach(l -> l.onGuardOrdersView(view));
    }

    static void ordersTerritory(OrdersTerritoryPayload state) {
        ClientCache.set(state);
        LISTENERS.forEach(l -> l.onOrdersTerritory(state));
    }

    static void personalView(PersonalViewPayload view) {
        ClientCache.set(view);
        LISTENERS.forEach(l -> l.onPersonalView(view));
    }

    static void guardFocus(GuardFocusViewPayload view) {
        ClientCache.set(view);
        LISTENERS.forEach(l -> l.onGuardFocus(view));
    }

    static void guardNumbers(GuardNumbersPayload numbers) {
        ClientCache.set(numbers);
    }

    static void guardVitals(GuardVitalsPayload vitals) {
        ClientCache.set(vitals);
    }

    static void settlementBanner(SettlementBannerPayload banner) {
        LISTENERS.forEach(l -> l.onSettlementBanner(banner));
    }

    static void followers(FollowersPayload followers) {
        ClientCache.set(followers);
        LISTENERS.forEach(l -> l.onFollowers(followers));
    }

    static void rideBlockers(RideBlockersPayload payload) {
        LISTENERS.forEach(l -> l.onRideBlockers(payload));
    }

    static void actionResult(ActionResultPayload result) {
        ClientCache.set(result);
        LISTENERS.forEach(l -> l.onActionResult(result));
    }
}
