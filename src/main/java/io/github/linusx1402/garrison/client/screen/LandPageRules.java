package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.network.CostLine;
import io.github.linusx1402.garrison.network.LandInfo;
import io.github.linusx1402.garrison.network.UpgradeInfo;

/** The pure decisions of the Land page: where the pieces go and why the Upgrade button may be disabled. */
final class LandPageRules {
    /** Space between the map and the column beside it. */
    static final int GAP = 6;
    /** The map shows at least 15x11 chunks at the smallest zoom (4 px) inside its 1 px frame. */
    static final int MAP_MIN_W = 62;
    static final int MAP_MIN_H = 46;
    /** The info column needs this much to hold a cost row. */
    static final int SIDE_MIN_W = 96;
    /** From this much room for the map and what sits beside it, the upgrade moves into the column beside the map. */
    static final int TALL = 200;

    private LandPageRules() {}

    /**
     * Where the map and the column beside it go.
     *
     * @param mapW          map width
     * @param mapH          map height
     * @param sideW         width of the column right of the map
     * @param upgradeBeside the upgrade section sits in that column; false: below the map at full width (the page scrolls to it)
     */
    record Layout(int mapW, int mapH, int sideW, boolean upgradeBeside) {}

    /** @param w the content width; @param availH the height from the content top to the pinned buttons */
    static Layout layout(int w, int availH) {
        int mapW = Math.max(MAP_MIN_W, w * 55 / 100);
        if (w - mapW - GAP < SIDE_MIN_W) mapW = Math.max(MAP_MIN_W, w - GAP - SIDE_MIN_W);
        int side = Math.max(0, w - mapW - GAP);
        boolean tall = availH >= TALL;
        int mapH = tall ? Math.min(availH, 170) : Math.max(MAP_MIN_H + 18, Math.min(availH, 120));
        return new Layout(mapW, mapH, side, tall);
    }

    enum UpgradeBlock {
        NONE,
        NOT_MANAGER,
        /** The village footprint is still being measured. */
        PENDING,
        MAX_LEVEL,
        NO_PRICE,
        REPUTATION,
        ITEMS
    }

    /** Why Upgrade is disabled, in the order the server checks. */
    static UpgradeBlock upgradeBlock(LandInfo info, boolean manages) {
        if (!manages) return UpgradeBlock.NOT_MANAGER;
        if (info.pending()) return UpgradeBlock.PENDING;
        if (info.level().next().isEmpty()) return UpgradeBlock.MAX_LEVEL;
        UpgradeInfo up = info.upgrade().orElse(null);
        if (up == null) return UpgradeBlock.NO_PRICE;
        if (up.reputationHave() < up.reputationNeeded()) return UpgradeBlock.REPUTATION;
        if (!up.creative() && up.costs().stream().anyMatch(LandPageRules::short_)) return UpgradeBlock.ITEMS;
        return UpgradeBlock.NONE;
    }

    static boolean short_(CostLine line) {
        return line.have() < line.count();
    }

    /** Lang key (after {@code message.guardvillagersgarrison.land.}) that says why; null for NONE. */
    static String reasonKey(UpgradeBlock block) {
        return switch (block) {
            case NONE -> null;
            case NOT_MANAGER -> "not_manager";
            case PENDING -> "upgrade_pending";
            case MAX_LEVEL -> "upgrade_max";
            case NO_PRICE -> "upgrade_no_cost";
            case REPUTATION -> "upgrade_reputation";
            case ITEMS -> "upgrade_cost";
        };
    }
}
