package io.github.linusx1402.garrison.client.baton;

/** What a baton click does. Lives on the client only; sneak + scroll cycles through the modes. */
public enum BatonMode {
    RECTANGLE("rectangle"),
    CIRCLE("circle"),
    POST("post"),
    PATROL("patrol"),
    REMOVE("remove");

    private final String id;

    BatonMode(String id) {
        this.id = id;
    }

    public String translationKey() {
        return "message.guardvillagersgarrison.baton.mode." + id;
    }

    /** True for the modes that draw a shape and so have a height. */
    public boolean drawsArea() {
        return this == RECTANGLE || this == CIRCLE;
    }

    public BatonMode step(int steps) {
        BatonMode[] all = values();
        return all[Math.floorMod(ordinal() + steps, all.length)];
    }
}
