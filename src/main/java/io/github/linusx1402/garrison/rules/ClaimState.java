package io.github.linusx1402.garrison.rules;

/** Whether a player may claim a settlement now. The first reason that applies wins, in this order. */
public enum ClaimState {
    OK,
    /** The settlement already has an owner. */
    OWNED,
    NO_RANK,
    /** The player owns the most settlements allowed. */
    LIMIT,
    NO_EMERALDS,
    /** Abandoned with a whitelist: only the whitelisted players may claim it, and this player is not one. */
    WHITELIST_ONLY;

    /** @param whitelistOnly nobody owns it, its whitelist is not empty and the player is not on it */
    public static ClaimState of(boolean owned, boolean whitelistOnly, boolean commander, int ownedCount, int limit, int emeralds, int price,
                                boolean creative) {
        if (owned) return OWNED;
        if (whitelistOnly) return WHITELIST_ONLY;
        if (!commander) return NO_RANK;
        if (ownedCount >= limit) return LIMIT;
        if (!creative && emeralds < price) return NO_EMERALDS;
        return OK;
    }

    /** Only an owned settlement has a Players page (its lists); the board hides the card and the page otherwise. */
    public static boolean hasPlayersPage(ClaimState claim) {
        return claim == OWNED;
    }
}
