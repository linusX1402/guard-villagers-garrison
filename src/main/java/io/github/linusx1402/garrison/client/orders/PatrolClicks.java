package io.github.linusx1402.garrison.client.orders;

/**
 * What a use-key click means for routes, as a pure function of the mode and what is aimed at. The caller turns the
 * answer into a packet or a selection change.
 */
public final class PatrolClicks {
    private PatrolClicks() {}

    public enum Kind {
        /** Not about routes: the area / post / remove-post-or-area logic handles the click. */
        OTHER,
        /** Name prompt, then {@code StartRoute}. */
        START_ROUTE,
        /** {@code InsertRoutePoint} after the selected point. */
        INSERT,
        SELECT,
        DESELECT,
        /** {@code FinishRoute} at the aimed point. */
        FINISH,
        /** {@code AssignRoute} of the remembered guard to the aimed point's route. */
        ASSIGN,
        /** {@code RemoveRoutePoint}. */
        REMOVE_POINT,
        /** {@code RemoveRoute}. */
        REMOVE_ROUTE,
        /** Sneak + click on something that is not a route point: forget the selection and the remembered guard. */
        CLEAR
    }

    /**
     * @param aimedPoint     a route point of the active territory is aimed at
     * @param aimedSelected  that point is the selected one
     * @param hasSelection   a route point is selected
     * @param guardPending   a guard is remembered and has not expired
     * @param aimedFreeSpot  a block is aimed at that is not a route point (the spot it means is the candidate)
     */
    public static Kind decide(OrdersMode mode, boolean sneaking, boolean aimedPoint, boolean aimedSelected,
                              boolean hasSelection, boolean guardPending, boolean aimedFreeSpot) {
        if (!sneaking && aimedPoint && guardPending) return Kind.ASSIGN;
        switch (mode) {
            case PATROL -> {
                if (sneaking) return aimedPoint ? Kind.FINISH : Kind.CLEAR;
                if (aimedPoint) return aimedSelected ? Kind.DESELECT : Kind.SELECT;
                if (aimedFreeSpot) return hasSelection ? Kind.INSERT : Kind.START_ROUTE;
                return Kind.OTHER;
            }
            case REMOVE -> {
                if (sneaking) return aimedPoint ? Kind.REMOVE_ROUTE : Kind.CLEAR;
                return aimedPoint ? Kind.REMOVE_POINT : Kind.OTHER;
            }
            default -> {
                return sneaking ? Kind.CLEAR : Kind.OTHER;
            }
        }
    }
}
