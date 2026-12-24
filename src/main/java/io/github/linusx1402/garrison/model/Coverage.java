package io.github.linusx1402.garrison.model;

/**
 * What a territory offers a guard of each role. A role is "missing" when an assignment to it would have nothing to
 * guard. Whether a post is still free is not looked at here: {@code command.PostHolders} refuses a taken one.
 */
public final class Coverage {
    public static final int AREA = 1;
    public static final int POST = 2;
    public static final int PATROL = 4;
    private static final int ALL = AREA | POST | PATROL;

    private Coverage() {}

    public static boolean hasPatrol(Territory t) {
        return t.routes().stream().anyMatch(r -> r.points().size() >= 2);
    }

    /** Bitmask of the roles ({@link #AREA}, {@link #POST}, {@link #PATROL}) the territory cannot serve. */
    public static int missing(Territory t) {
        int mask = 0;
        if (t.areas().isEmpty()) mask |= AREA;
        if (t.posts().isEmpty()) mask |= POST;
        if (!hasPatrol(t)) mask |= PATROL;
        return mask;
    }

    /** The bit of a role; 0 for roles that are not assigned to a territory. */
    public static int bit(GuardRole role) {
        return switch (role) {
            case AREA -> AREA;
            case POST -> POST;
            case PATROL -> PATROL;
            default -> 0;
        };
    }

    /** True when nothing at all can be guarded: every role is missing. */
    public static boolean nothing(int missing) {
        return (missing & ALL) == ALL;
    }

    /** Refusal key (under {@code order.}) for a role the territory cannot serve. */
    public static String refusalKey(GuardRole role) {
        return switch (role) {
            case POST -> "nothing_post";
            case PATROL -> "nothing_patrol";
            default -> "nothing_area";
        };
    }

    /** The role a scroll click on a guard uses: area, else patrol, else post; null when nothing can be guarded. */
    public static GuardRole scrollRole(Territory t) {
        int missing = missing(t);
        if ((missing & AREA) == 0) return GuardRole.AREA;
        if ((missing & PATROL) == 0) return GuardRole.PATROL;
        if ((missing & POST) == 0) return GuardRole.POST;
        return null;
    }
}
