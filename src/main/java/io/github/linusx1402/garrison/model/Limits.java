package io.github.linusx1402.garrison.model;

/** Size limits from the plan, applied to every network list and string. */
public final class Limits {
    public static final int NAME_LENGTH = 32;
    /** Recent-activity lines kept per player and settlement. */
    public static final int ACTIVITY_LOG = 8;

    /** Trims and cuts a typed name to the maximum, so a programmatic EditBox.setValue can never send too much. */
    public static String clampName(String name) {
        String t = name.trim();
        return t.length() > NAME_LENGTH ? t.substring(0, NAME_LENGTH).trim() : t;
    }

    public static final int TERRITORIES_PER_SETTLEMENT = 32;
    public static final int AREAS_PER_TERRITORY = 32;
    public static final int POSTS_PER_TERRITORY = 32;
    public static final int ROUTES_PER_TERRITORY = 8;
    /** Points per route. */
    public static final int PATROL_POINTS = 32;
    public static final int RECT_SIDE = 128;
    public static final int CIRCLE_RADIUS = 64;
    public static final int SHAPE_HEIGHT = 64;

    /** Claimed chunks per settlement (codec and stream bound). */
    public static final int LAND_CHUNKS_MAX = 1024;
    /** Chunks per claim or release request. */
    public static final int LAND_BATCH = 64;
    /** Every chunk of a batch lies within this Chebyshev distance of the desk's chunk. */
    public static final int LAND_BATCH_REACH = 32;
    /** Other settlements' chunks sent to a client, in all (the nearest; every claim in the dimension when fewer). */
    public static final int LAND_NEIGHBOUR_CHUNKS = 16384;
    /** Neighbouring settlements sent to a client. */
    public static final int LAND_NEIGHBOURS = 512;

    private Limits() {}
}
