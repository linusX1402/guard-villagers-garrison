package io.github.linusx1402.garrison.client.orders;

/** What an orders scroll click does. Lives on the client only; sneak + scroll cycles through the modes. */
public enum OrdersMode {
    RECTANGLE("rectangle"),
    CIRCLE("circle"),
    POST("post"),
    PATROL("patrol"),
    REMOVE("remove");

    private final String id;

    OrdersMode(String id) {
        this.id = id;
    }

    public String translationKey() {
        return "message.guardvillagersgarrison.orders.mode." + id;
    }

    /** True for the modes that draw a shape and so have a height. */
    public boolean drawsArea() {
        return this == RECTANGLE || this == CIRCLE;
    }

    public OrdersMode step(int steps) {
        OrdersMode[] all = values();
        return all[Math.floorMod(ordinal() + steps, all.length)];
    }
}
