package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SettlementAccessTest {
    private final UUID owner = UUID.randomUUID();
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();

    private SettlementAccess owned() {
        return SettlementAccess.NONE.withOwner(Optional.of(owner));
    }

    @Test
    void unownedHasNoLists() {
        SettlementAccess x = new SettlementAccess(Optional.empty(), Set.of(), Set.of(b));
        assertEquals(SettlementAccess.NONE, x);
        assertEquals(SettlementAccess.NONE, SettlementAccess.NONE.withWhitelisted(a).withBlacklisted(b));
    }

    @Test
    void addingToOneListRemovesFromTheOther() {
        SettlementAccess x = owned().withWhitelisted(a);
        assertTrue(x.whitelist().contains(a));
        x = x.withBlacklisted(a);
        assertFalse(x.whitelist().contains(a));
        assertTrue(x.blacklist().contains(a));
        x = x.withWhitelisted(a);
        assertTrue(x.whitelist().contains(a));
        assertFalse(x.blacklist().contains(a));
        assertEquals(owned(), x.without(a));
    }

    @Test
    void ownerIsOnNeitherList() {
        assertEquals(owned(), owned().withWhitelisted(owner).withBlacklisted(owner));
        SettlementAccess x = owned().withWhitelisted(a).withOwner(Optional.of(a));
        assertTrue(x.whitelist().isEmpty());
        assertEquals(Optional.of(a), x.owner());
    }

    @Test
    void overlapKeepsTheBlacklist() {
        SettlementAccess x = new SettlementAccess(Optional.of(owner), Set.of(a, b), Set.of(a));
        assertEquals(Set.of(b), x.whitelist());
        assertEquals(Set.of(a), x.blacklist());
    }

    @Test
    void clearingTheOwnerWithoutWhitelistClearsTheBlacklistToo() {
        SettlementAccess left = owned().withBlacklisted(b).withOwner(Optional.empty());
        assertEquals(SettlementAccess.NONE, left);
        assertTrue(left.openToRank());
    }

    @Test
    void clearingTheOwnerWithWhitelistKeepsBothLists() {
        SettlementAccess left = owned().withWhitelisted(a).withBlacklisted(b).withOwner(Optional.empty());
        assertTrue(left.owner().isEmpty());
        assertEquals(Set.of(a), left.whitelist());
        assertEquals(Set.of(b), left.blacklist());
        assertFalse(left.openToRank());
        // a claimer leaves the whitelist, the lists otherwise stay
        SettlementAccess claimed = left.withOwner(Optional.of(a));
        assertEquals(Set.of(), claimed.whitelist());
        assertEquals(Set.of(b), claimed.blacklist());
    }

    @Test
    void listsAreCappedAndFullReports() {
        SettlementAccess x = owned();
        for (int i = 0; i < NetLimits.TRUSTED_PLAYERS + 5; i++) x = x.withWhitelisted(UUID.randomUUID());
        assertEquals(NetLimits.TRUSTED_PLAYERS, x.whitelist().size());
        assertTrue(x.full(false));
        assertFalse(x.full(true));
        assertSame(x, x.withWhitelisted(UUID.randomUUID()));

        Set<UUID> many = new LinkedHashSet<>();
        for (int i = 0; i < NetLimits.TRUSTED_PLAYERS + 10; i++) many.add(UUID.randomUUID());
        assertEquals(NetLimits.TRUSTED_PLAYERS, new SettlementAccess(Optional.of(owner), Set.of(), many).blacklist().size());
    }

    @Test
    void setsAreImmutable() {
        SettlementAccess x = owned().withWhitelisted(a);
        assertThrows(UnsupportedOperationException.class, () -> x.whitelist().add(b));
        assertThrows(UnsupportedOperationException.class, () -> x.blacklist().add(b));
    }

    @Test
    void codecRoundTripAndMissingKeys() {
        SettlementAccess x = owned().withWhitelisted(a).withBlacklisted(b);
        var json = SettlementAccess.CODEC.encodeStart(JsonOps.INSTANCE, x).getOrThrow();
        assertEquals(x, SettlementAccess.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
        var bare = new com.google.gson.JsonObject();
        assertEquals(SettlementAccess.NONE, SettlementAccess.CODEC.parse(JsonOps.INSTANCE, bare).getOrThrow());
    }
}
