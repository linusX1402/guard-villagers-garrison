package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.SettlementAccess;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SettlementRuleTest {
    private final UUID owner = UUID.randomUUID();
    private final UUID white = UUID.randomUUID();
    private final UUID black = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final SettlementAccess owned = SettlementAccess.NONE.withOwner(Optional.of(owner))
            .withWhitelisted(white).withBlacklisted(black);

    @Test
    void ownedNeedsNoRankButOwnerOrWhitelist() {
        assertTrue(SettlementRule.manages(owned, owner, false));
        assertTrue(SettlementRule.manages(owned, white, false));
        assertFalse(SettlementRule.manages(owned, other, true));
        assertFalse(SettlementRule.manages(owned, black, true));
    }

    @Test
    void unownedNeedsRank() {
        assertTrue(SettlementRule.manages(SettlementAccess.NONE, other, true));
        assertFalse(SettlementRule.manages(SettlementAccess.NONE, other, false));
    }

    @Test
    void abandonedWithWhitelistIsManagedByThemOnly() {
        SettlementAccess left = owned.withOwner(Optional.empty());
        assertTrue(SettlementRule.manages(left, white, false));
        assertFalse(SettlementRule.manages(left, other, true));
        assertFalse(SettlementRule.manages(left, owner, true));
        assertFalse(SettlementRule.manages(left, black, true));
    }

    @Test
    void abandonedWithoutWhitelistNeedsRank() {
        SettlementAccess left = SettlementAccess.NONE.withOwner(Optional.of(owner)).withBlacklisted(black).withOwner(Optional.empty());
        assertTrue(SettlementRule.manages(left, black, true));
        assertFalse(SettlementRule.manages(left, other, false));
    }

    @Test
    void ownerOnly() {
        assertTrue(SettlementRule.ownerOnly(owned, owner));
        assertFalse(SettlementRule.ownerOnly(owned, white));
        assertFalse(SettlementRule.ownerOnly(SettlementAccess.NONE, owner));
    }

    @Test
    void rename() {
        assertTrue(SettlementRule.mayRename(owned, owner, false));
        assertFalse(SettlementRule.mayRename(owned, white, true));
        assertTrue(SettlementRule.mayRename(SettlementAccess.NONE, other, true));
        assertFalse(SettlementRule.mayRename(SettlementAccess.NONE, other, false));
    }

    @Test
    void dissolveOwnedIsOwnerOnly() {
        for (boolean village : new boolean[] {true, false}) {
            assertEquals(SettlementRule.Dissolve.OK, SettlementRule.dissolve(village, owned, owner, false, false));
            assertEquals(SettlementRule.Dissolve.ONLY_OWNER, SettlementRule.dissolve(village, owned, white, true, true));
            assertEquals(SettlementRule.Dissolve.ONLY_OWNER, SettlementRule.dissolve(village, owned, other, true, true));
        }
    }

    @Test
    void dissolveUnownedVillageNeedsRank() {
        assertEquals(SettlementRule.Dissolve.OK, SettlementRule.dissolve(true, SettlementAccess.NONE, other, true, false));
        assertEquals(SettlementRule.Dissolve.NEEDS_RANK, SettlementRule.dissolve(true, SettlementAccess.NONE, other, false, true));
    }

    @Test
    void dissolveUnownedWithWhitelistNeedsWhitelistRankAndRoom() {
        SettlementAccess listed = new SettlementAccess(Optional.empty(), java.util.Set.of(white), java.util.Set.of());
        for (boolean village : new boolean[] {true, false}) {
            assertEquals(SettlementRule.Dissolve.OK, SettlementRule.dissolve(village, listed, white, true, true));
            assertEquals(SettlementRule.Dissolve.ONLY_WHITELISTED, SettlementRule.dissolve(village, listed, white, false, true));
            assertEquals(SettlementRule.Dissolve.ONLY_WHITELISTED, SettlementRule.dissolve(village, listed, white, true, false));
            assertEquals(SettlementRule.Dissolve.ONLY_WHITELISTED, SettlementRule.dissolve(village, listed, other, true, true));
        }
    }

    @Test
    void dissolveUnownedPlayerSettlementMustBeClaimed() {
        assertEquals(SettlementRule.Dissolve.CLAIM_FIRST, SettlementRule.dissolve(false, SettlementAccess.NONE, other, true, true));
        assertFalse(SettlementRule.dissolve(false, SettlementAccess.NONE, other, true, true).allowed());
    }

    @Test
    void blacklisted() {
        assertTrue(SettlementRule.blacklisted(owned, black));
        assertFalse(SettlementRule.blacklisted(owned, white));
        assertFalse(SettlementRule.blacklisted(SettlementAccess.NONE, black));
    }
}
