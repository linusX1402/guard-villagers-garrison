package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.screen.LandPageRules.UpgradeBlock;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.network.CostLine;
import io.github.linusx1402.garrison.network.LandInfo;
import io.github.linusx1402.garrison.network.UpgradeInfo;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class LandPageRulesTest {
    private static LandInfo info(SettlementLevel level, boolean pending, UpgradeInfo up) {
        return new LandInfo(level, 9, 4, 0L, List.of(), pending, List.of(), Optional.ofNullable(up), List.of());
    }

    private static UpgradeInfo up(double have, double needed, boolean creative, int haveItems) {
        return new UpgradeInfo(SettlementLevel.VILLAGE, 25, 8, needed, have,
                List.of(new CostLine(Identifier.parse("minecraft:emerald"), false, 32, haveItems)), creative);
    }

    @Test
    void smallestWindowKeepsMapAndColumnApartWithinTheWidth() {
        // Panel 312 wide: content 284; room above the pinned buttons about 145 to 163.
        for (int avail : new int[] {145, 163}) {
            var l = LandPageRules.layout(284, avail);
            assertTrue(l.mapW() >= LandPageRules.MAP_MIN_W);
            assertTrue(l.mapH() >= LandPageRules.MAP_MIN_H);
            assertTrue(l.mapH() <= Math.max(avail, 64));
            assertTrue(l.mapW() + LandPageRules.GAP + l.sideW() <= 284);
            assertTrue(l.sideW() >= LandPageRules.SIDE_MIN_W);
            assertFalse(l.upgradeBeside());
        }
    }

    @Test
    void tallWindowPutsTheUpgradeBesideTheMap() {
        var l = LandPageRules.layout(308, 300);
        assertTrue(l.upgradeBeside());
        assertEquals(300, l.mapH());
        assertTrue(l.mapW() + LandPageRules.GAP + l.sideW() <= 308);
    }

    @Test
    void blockersFollowTheServersOrder() {
        assertEquals(UpgradeBlock.NOT_MANAGER, LandPageRules.upgradeBlock(info(SettlementLevel.HAMLET, false, up(9, 1, false, 32)), false));
        assertEquals(UpgradeBlock.PENDING, LandPageRules.upgradeBlock(info(SettlementLevel.HAMLET, true, up(9, 1, false, 32)), true));
        assertEquals(UpgradeBlock.MAX_LEVEL, LandPageRules.upgradeBlock(info(SettlementLevel.CASTLE, false, null), true));
        assertEquals(UpgradeBlock.NO_PRICE, LandPageRules.upgradeBlock(info(SettlementLevel.HAMLET, false, null), true));
        assertEquals(UpgradeBlock.REPUTATION, LandPageRules.upgradeBlock(info(SettlementLevel.HAMLET, false, up(1, 5, false, 0)), true));
        assertEquals(UpgradeBlock.ITEMS, LandPageRules.upgradeBlock(info(SettlementLevel.HAMLET, false, up(9, 5, false, 31)), true));
        assertEquals(UpgradeBlock.NONE, LandPageRules.upgradeBlock(info(SettlementLevel.HAMLET, false, up(9, 5, false, 32)), true));
    }

    @Test
    void creativeNeedsNoItemsButStillReputation() {
        assertEquals(UpgradeBlock.NONE, LandPageRules.upgradeBlock(info(SettlementLevel.HAMLET, false, up(9, 5, true, 0)), true));
        assertEquals(UpgradeBlock.REPUTATION, LandPageRules.upgradeBlock(info(SettlementLevel.HAMLET, false, up(1, 5, true, 0)), true));
    }

    @Test
    void everyBlockerHasAReasonKey() {
        assertNull(LandPageRules.reasonKey(UpgradeBlock.NONE));
        for (UpgradeBlock b : UpgradeBlock.values()) if (b != UpgradeBlock.NONE) assertTrue(LandPageRules.reasonKey(b) != null);
    }
}
