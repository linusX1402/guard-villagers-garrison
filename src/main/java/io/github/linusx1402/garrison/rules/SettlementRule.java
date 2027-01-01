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

    /** Rename: the owner of an owned settlement, an operator for an unowned one. */
    public static boolean mayRename(SettlementAccess access, UUID player, boolean operator) {
        return access.owner().isPresent() ? ownerOnly(access, player) : operator;
    }

    /** Why a player may or may not dissolve a settlement from the desk. Operators get no extra right here (the command stays). */
    public enum Dissolve {
        OK,
        /** Owned by somebody else. */
        ONLY_OWNER,
        /** Natural village nobody owns, no whitelist: needs the commander rank. */
        NEEDS_RANK,
        /** Nobody owns it but a whitelist exists: only whitelisted players who could claim it (rank and room). */
        ONLY_WHITELISTED,
        /** Player-founded, nobody owns it, no whitelist: it must be claimed first. */
        CLAIM_FIRST;

        public boolean allowed() {
            return this == OK;
        }
    }

    /**
     * Owned: the owner only. Unowned with a whitelist: whitelisted players who have the rank and room for another settlement.
     * Unowned without a whitelist: a village, for anybody with the rank; a player settlement, nobody (claim it first).
     *
     * @param village true for a natural village, false for a player-founded settlement
     * @param hasRoom the player owns fewer settlements than allowed
     */
    public static Dissolve dissolve(boolean village, SettlementAccess access, UUID player, boolean hasRank, boolean hasRoom) {
        if (access.owner().isPresent()) return ownerOnly(access, player) ? Dissolve.OK : Dissolve.ONLY_OWNER;
        if (!access.whitelist().isEmpty()) {
            return access.whitelist().contains(player) && hasRank && hasRoom ? Dissolve.OK : Dissolve.ONLY_WHITELISTED;
        }
        if (!village) return Dissolve.CLAIM_FIRST;
        return hasRank ? Dissolve.OK : Dissolve.NEEDS_RANK;
    }

    /** True when the settlement's blacklist holds the player. */
    public static boolean blacklisted(SettlementAccess access, UUID player) {
        return access.blacklist().contains(player);
    }
}
