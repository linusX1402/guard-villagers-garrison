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

    /** M4-S3: a camp has no patrol routes, so the patrol mode is left out while the camp is selected. */
    public boolean availableFor(boolean camp) {
        return !camp || this != PATROL;
    }

    public OrdersMode step(int steps) {
        OrdersMode[] all = values();
        return all[Math.floorMod(ordinal() + steps, all.length)];
    }

    /** Steps like {@link #step(int)}, one mode at a time, skipping the modes not available for the selection. */
    public OrdersMode step(int steps, boolean camp) {
        OrdersMode at = this;
        int dir = Integer.signum(steps);
        for (int i = 0; i < Math.abs(steps); i++) {
            do {
                at = at.step(dir);
            } while (!at.availableFor(camp));
        }
        return at;
    }

    /** This mode, or the next available one when it is not available for the selection. */
    public OrdersMode available(boolean camp) {
        return availableFor(camp) ? this : step(1, camp);
    }
}
