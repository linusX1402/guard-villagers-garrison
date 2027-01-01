package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.GuardKind;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GearAccessRuleTest {
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    @Test
    void personalGuardIsEditedByItsOwnerAndTrustedPlayers() {
        assertTrue(GearAccessRule.mayEdit(GuardKind.PERSONAL, OWNER, Optional.of(OWNER), false, false, false));
        assertFalse(GearAccessRule.mayEdit(GuardKind.PERSONAL, OTHER, Optional.of(OWNER), false, true, true), "managing a settlement gives no personal gear");
        assertTrue(GearAccessRule.mayEdit(GuardKind.PERSONAL, OTHER, Optional.of(OWNER), true, false, false), "trusted");
        assertFalse(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.of(OWNER), true, false, true), "trust ends at the settlement");
        assertFalse(GearAccessRule.mayEdit(GuardKind.PERSONAL, OWNER, Optional.empty(), false, false, false));
    }

    @Test
    void settlementGuardIsEditedByItsOwnPlayerAndManagers() {
        assertTrue(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OWNER, Optional.of(OWNER), false, false, true), "its own player, even blacklisted");
        assertTrue(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.of(OWNER), false, true, true), "manager of an owned settlement");
        assertTrue(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.of(OWNER), false, true, false), "commander in an unowned settlement");
        assertFalse(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.of(OWNER), false, false, true));
        assertFalse(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.empty(), false, false, false));
    }

    @Test
    void villageGearNeedsAnOwnedSettlementAndAManager() {
        assertTrue(GearAccessRule.mayEdit(GuardKind.VILLAGE, OTHER, Optional.empty(), false, true, true));
        assertFalse(GearAccessRule.mayEdit(GuardKind.VILLAGE, OTHER, Optional.empty(), false, true, false), "unowned village: nobody");
        assertFalse(GearAccessRule.mayEdit(GuardKind.VILLAGE, OTHER, Optional.empty(), false, false, true));
    }

    @Test
    void nobodyEditsStrayGear() {
        assertFalse(GearAccessRule.mayEdit(GuardKind.STRAY, OWNER, Optional.of(OWNER), false, true, true));
        assertFalse(GearAccessRule.mayEdit(GuardKind.STRAY, OTHER, Optional.empty(), false, true, true));
    }
}
