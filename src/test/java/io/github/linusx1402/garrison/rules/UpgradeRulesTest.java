package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelSpec;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelTable;
import io.github.linusx1402.garrison.rules.UpgradeCost.CostEntry;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

/** M4-S2: the pure upgrade rules. */
class UpgradeRulesTest {
    private static final LevelTable TABLE = new LevelTable(
            new LevelSpec(16, 8, 0), new LevelSpec(36, 16, 150), new LevelSpec(64, 32, 200),
            new LevelSpec(100, 48, 250), new LevelSpec(144, 64, 300));
    private static final CostEntry EMERALD = new CostEntry(Identifier.parse("minecraft:emerald"), false, 32);
    private static final CostEntry LOGS = new CostEntry(Identifier.parse("minecraft:logs"), true, 64);
    private static final UpgradeCost COST = new UpgradeCost(List.of(EMERALD, LOGS));
    private static final Map<CostEntry, Integer> ENOUGH = Map.of(EMERALD, 32, LOGS, 64);

    private static Optional<UpgradeRefusal> check(SettlementLevel l, double rep, boolean cmd, Map<CostEntry, Integer> have, boolean creative) {
        return UpgradeRules.check(l, rep, cmd, have, COST, TABLE, creative);
    }

    @Test
    void allowsWhenEverythingFits() {
        assertEquals(Optional.empty(), check(SettlementLevel.OUTPOST, 150, true, ENOUGH, false));
    }

    @Test
    void castleIsTheMaximum() {
        assertEquals(Optional.of(UpgradeRefusal.MAX_LEVEL), check(SettlementLevel.CASTLE, 10000, true, ENOUGH, false));
    }

    @Test
    void reputationOfTheNextLevelIsNeeded() {
        assertEquals(Optional.of(UpgradeRefusal.REPUTATION), check(SettlementLevel.OUTPOST, 149.9, true, ENOUGH, false));
        assertEquals(Optional.empty(), check(SettlementLevel.OUTPOST, 150, true, ENOUGH, false));
        assertEquals(Optional.of(UpgradeRefusal.REPUTATION), check(SettlementLevel.HAMLET, 150, true, ENOUGH, false), "village needs 200");
        assertEquals(Optional.empty(), check(SettlementLevel.HAMLET, 200, true, ENOUGH, false));
    }

    @Test
    void noCommanderRankCountsAsTooLowReputation() {
        assertEquals(Optional.of(UpgradeRefusal.REPUTATION), check(SettlementLevel.OUTPOST, 500, false, ENOUGH, false));
    }

    @Test
    void shortCostIsRefusedAndListed() {
        Map<CostEntry, Integer> have = Map.of(EMERALD, 32, LOGS, 63);
        assertEquals(Optional.of(UpgradeRefusal.COST), check(SettlementLevel.OUTPOST, 150, true, have, false));
        assertEquals(List.of(new UpgradeRules.Missing(LOGS, 63)), UpgradeRules.missing(COST, have));
        assertEquals(2, UpgradeRules.missing(COST, Map.of()).size(), "absent entries count as zero");
    }

    @Test
    void creativePaysNothingButStillNeedsReputation() {
        assertEquals(Optional.empty(), check(SettlementLevel.OUTPOST, 150, true, Map.of(), true));
        assertEquals(Optional.of(UpgradeRefusal.REPUTATION), check(SettlementLevel.OUTPOST, 10, true, Map.of(), true));
    }

    @Test
    void levelCheckComesBeforeReputationBeforeCost() {
        assertEquals(Optional.of(UpgradeRefusal.MAX_LEVEL), check(SettlementLevel.CASTLE, 0, false, Map.of(), false));
        assertEquals(Optional.of(UpgradeRefusal.REPUTATION), check(SettlementLevel.OUTPOST, 0, true, Map.of(), false));
    }
}
