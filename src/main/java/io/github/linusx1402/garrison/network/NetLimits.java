package io.github.linusx1402.garrison.network;

/** Distances and list sizes shared by the payload codecs and the server handlers. */
public final class NetLimits {
    /** Board and guard actions from the screens. */
    public static final double BOARD_REACH = 8;
    public static final double GUARD_REACH = 8;
    /**
     * The nearest point of an orders scroll target (a shape or spot) must be this close to the player. How far a guard may
     * be that follows or mounts with the scroll is the config value {@code scrollOrderRange}; placement orders have no guard distance.
     */
    public static final double ORDERS_REACH = 64;
    /** Effect icons in one {@link GuardVitalsPayload}. */
    public static final int SHOWN_EFFECTS = 32;
    /** Guards listed in one snapshot. */
    public static final int LISTED_GUARDS = 128;
    public static final int TRUSTED_PLAYERS = 64;
    /** Blocked spots and stuck marks listed per territory, each. */
    public static final int STATUS_MARKS = 128;
    /** Names in snapshots are cut to this length. */
    public static final int TEXT = 32;
    /** A guard's name with its fixed number, "Ulf #2". */
    public static final int LABEL = TEXT + 12;
    /** Shapes with assigned guards listed for the orders scroll (one settlement and the viewer's camp). */
    public static final int ASSIGNED_SHAPES = 1024;
    /** Guards following one player. */
    public static final int FOLLOWERS = 256;
    /** Rows of the Personal Guards screen: personal guards, and owned settlement guards. */
    public static final int PERSONAL_ROWS = 256;
    public static final int OWNED_ROWS = 128;
    /** Settlements in the tally of the Personal Guards screen (one row each, so never more than the guards allow). */
    public static final int SETTLEMENT_TALLIES = 64;
    /** Guards in one multi-select order of the Personal Guards screen. */
    public static final int MULTI_GUARDS = PERSONAL_ROWS + OWNED_ROWS;

    private NetLimits() {}
}
