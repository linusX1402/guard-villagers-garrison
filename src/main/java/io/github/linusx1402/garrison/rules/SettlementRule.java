package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.model.SettlementAccess;
import java.util.UUID;

/** The one rule on who may manage a settlement. Pure: callers pass the rank and operator status they looked up. */
public final class SettlementRule {
    private SettlementRule() {}

    /**
     * Owned: the owner or a whitelisted player, no rank needed. Abandoned with a whitelist: only the whitelisted players.
     * Unowned without a whitelist: whoever has the commander rank.
     */
    public static boolean manages(SettlementAccess access, UUID player, boolean hasRank) {
        if (access.openToRank()) return hasRank;
        return access.owner().filter(player::equals).isPresent() || access.whitelist().contains(player);
    }

    /** True for the owner of an owned settlement. */
    public static boolean ownerOnly(SettlementAccess access, UUID player) {
        return access.owner().filter(player::equals).isPresent();
    }

    /** Owned: the owner. Unowned: an operator. */
    public static boolean mayRenameOrDissolve(SettlementAccess access, UUID player, boolean operator) {
        return access.owner().isPresent() ? ownerOnly(access, player) : operator;
    }

    /** True when the settlement's blacklist holds the player. */
    public static boolean blacklisted(SettlementAccess access, UUID player) {
        return access.blacklist().contains(player);
    }
}
