package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelTable;
import io.github.linusx1402.garrison.rules.UpgradeCost.CostEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The pure rules of an upgrade: one level at a time, enough reputation, the whole cost in the inventory. */
public final class UpgradeRules {
    private UpgradeRules() {}

    /** A cost entry the player does not fully have, with how many they have. */
    public record Missing(CostEntry entry, int have) {}

    /**
     * Why the player can't buy the next level, or empty when they can. Checked in the order max level, reputation,
     * cost. Every manager may upgrade: whether the player is one is checked by the caller, no rank is needed. A creative player pays nothing, so the cost is skipped.
     * {@code have} is what the inventory holds per entry (see {@link UpgradeInventory#countAll}).
     */
    public static Optional<UpgradeRefusal> check(SettlementLevel current, double reputation,
                                                 Map<CostEntry, Integer> have, UpgradeCost cost, LevelTable table, boolean creative) {
        Optional<SettlementLevel> next = current.next();
        if (next.isEmpty()) return Optional.of(UpgradeRefusal.MAX_LEVEL);
        if (reputation < table.spec(next.get()).reputation()) return Optional.of(UpgradeRefusal.REPUTATION);
        if (!creative && !missing(cost, have).isEmpty()) return Optional.of(UpgradeRefusal.COST);
        return Optional.empty();
    }

    /** The entries (in cost order) of which the player has fewer than needed. */
    public static List<Missing> missing(UpgradeCost cost, Map<CostEntry, Integer> have) {
        List<Missing> out = new ArrayList<>();
        for (CostEntry e : cost.entries()) {
            int n = have.getOrDefault(e, 0);
            if (n < e.count()) out.add(new Missing(e, n));
        }
        return out;
    }
}
