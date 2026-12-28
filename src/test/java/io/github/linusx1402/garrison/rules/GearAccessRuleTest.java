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
    void personalGuardIsEditedByItsOwnerOnly() {
        assertTrue(GearAccessRule.mayEdit(GuardKind.PERSONAL, OWNER, Optional.of(OWNER), false, false));
        assertFalse(GearAccessRule.mayEdit(GuardKind.PERSONAL, OTHER, Optional.of(OWNER), true, true), "managing a settlement gives no personal gear");
        assertFalse(GearAccessRule.mayEdit(GuardKind.PERSONAL, OWNER, Optional.empty(), false, false));
    }

    @Test
    void settlementGuardIsEditedByItsOwnPlayerAndManagers() {
        assertTrue(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OWNER, Optional.of(OWNER), false, true), "its own player, even blacklisted");
        assertTrue(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.of(OWNER), true, true), "manager of an owned settlement");
        assertTrue(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.of(OWNER), true, false), "commander in an unowned settlement");
        assertFalse(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.of(OWNER), false, true));
        assertFalse(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.empty(), false, false));
    }

    @Test
    void villageGearNeedsAnOwnedSettlementAndAManager() {
        assertTrue(GearAccessRule.mayEdit(GuardKind.VILLAGE, OTHER, Optional.empty(), true, true));
        assertFalse(GearAccessRule.mayEdit(GuardKind.VILLAGE, OTHER, Optional.empty(), true, false), "unowned village: nobody");
        assertFalse(GearAccessRule.mayEdit(GuardKind.VILLAGE, OTHER, Optional.empty(), false, true));
    }

    @Test
    void nobodyEditsStrayGear() {
        assertFalse(GearAccessRule.mayEdit(GuardKind.STRAY, OWNER, Optional.of(OWNER), true, true));
        assertFalse(GearAccessRule.mayEdit(GuardKind.STRAY, OTHER, Optional.empty(), true, true));
    }
}
