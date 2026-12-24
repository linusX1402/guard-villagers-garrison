package io.github.linusx1402.garrison.network;

/** Distances and list sizes shared by the payload codecs and the server handlers. */
public final class NetLimits {
    /** Board and guard actions from the screens. */
    public static final double BOARD_REACH = 8;
    public static final double GUARD_REACH = 8;
    /**
     * The nearest point of an orders scroll target (a shape or spot) must be this close to the player. How far a guard may
     * be that gets orders with the scroll is the config value {@code scrollOrderRange}.
     */
    public static final double ORDERS_REACH = 64;
    /** Guards listed in one snapshot. */
    public static final int LISTED_GUARDS = 128;
    public static final int TRUSTED_PLAYERS = 64;
    /** Blocked spots and stuck marks listed per territory, each. */
    public static final int STATUS_MARKS = 128;
    /** Names in snapshots are cut to this length. */
    public static final int TEXT = 32;
    /** Rows of the Personal Guards screen: personal guards, and owned settlement guards. */
    public static final int PERSONAL_ROWS = 256;
    public static final int OWNED_ROWS = 128;

    private NetLimits() {}
}
