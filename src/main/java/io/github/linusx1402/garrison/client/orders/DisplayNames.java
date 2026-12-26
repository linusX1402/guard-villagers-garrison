package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.model.Territory;

/** What an area, post or route is called on screen: its own name, or "Area n" / "Post n" / "Route n" (1-based position) when it has none. */
public final class DisplayNames {
    private DisplayNames() {}

    public static String area(String name, int index) {
        return Territory.shown(Territory.AREA_PREFIX, name, index);
    }

    public static String post(String name, int index) {
        return Territory.shown(Territory.POST_PREFIX, name, index);
    }

    public static String route(String name, int index) {
        return Territory.shown(Territory.ROUTE_PREFIX, name, index);
    }
}
