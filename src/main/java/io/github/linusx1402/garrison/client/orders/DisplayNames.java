package io.github.linusx1402.garrison.client.orders;

/** What a post or route is called on screen: its own name, or "Post n" / "Route n" (1-based position) when it has none. */
final class DisplayNames {
    private DisplayNames() {}

    static String post(String name, int index) {
        return name == null || name.isBlank() ? "Post " + (index + 1) : name;
    }

    static String route(String name, int index) {
        return name == null || name.isBlank() ? "Route " + (index + 1) : name;
    }
}
