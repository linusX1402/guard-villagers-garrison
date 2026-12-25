package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.GuardKind;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GearAccessRuleTest {
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID TERRITORY_OWNER = UUID.randomUUID();
    private static final UUID FRIEND = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    @Test
    void personalGuardIsEditedByItsOwnerOnly() {
        assertTrue(GearAccessRule.mayEdit(GuardKind.PERSONAL, OWNER, Optional.of(OWNER), List.of(), false));
        assertFalse(GearAccessRule.mayEdit(GuardKind.PERSONAL, FRIEND, Optional.of(OWNER), List.of(), true), "trust gives orders, not gear");
        assertFalse(GearAccessRule.mayEdit(GuardKind.PERSONAL, OTHER, Optional.of(OWNER), List.of(), false));
        assertFalse(GearAccessRule.mayEdit(GuardKind.PERSONAL, OWNER, Optional.empty(), List.of(), false));
    }

    @Test
    void settlementGuardIsEditedByOwnerTerritoryOwnersAndTheirTrusted() {
        List<UUID> owners = List.of(TERRITORY_OWNER);
        assertTrue(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OWNER, Optional.of(OWNER), owners, false), "its own owner");
        assertTrue(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, TERRITORY_OWNER, Optional.of(OWNER), owners, false), "a territory owner");
        assertTrue(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, FRIEND, Optional.of(OWNER), owners, true), "trusted by a territory owner");
        assertFalse(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.of(OWNER), owners, false));
        assertFalse(GearAccessRule.mayEdit(GuardKind.SETTLEMENT_OWNED, OTHER, Optional.empty(), List.of(), false));
    }

    @Test
    void nobodyEditsVillageOrStrayGear() {
        for (GuardKind kind : new GuardKind[] {GuardKind.VILLAGE, GuardKind.STRAY}) {
            assertFalse(GearAccessRule.mayEdit(kind, OWNER, Optional.of(OWNER), List.of(OWNER), true));
            assertFalse(GearAccessRule.mayEdit(kind, TERRITORY_OWNER, Optional.empty(), List.of(TERRITORY_OWNER), true));
        }
    }
}
