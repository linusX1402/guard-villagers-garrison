package io.github.linusx1402.garrison.data;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.RosterEntry;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class RosterTest {
    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();
    private static final UUID S1 = UUID.randomUUID();
    private static final UUID S2 = UUID.randomUUID();
    private static final GlobalPos POS = GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 64, 2));

    private static RosterEntry entry(UUID guard, Optional<UUID> owner, Optional<UUID> settlement, long lastSeen) {
        return new RosterEntry(guard, "", owner, settlement, GuardRole.HOME, Optional.empty(), POS, lastSeen,
                settlement.isPresent() ? 7L : 0L, false, false);
    }

    private static Set<UUID> ids(List<RosterEntry> entries) {
        Set<UUID> out = new HashSet<>();
        entries.forEach(e -> out.add(e.guard()));
        assertEquals(entries.size(), out.size(), "no duplicates");
        return out;
    }

    @Test
    void putReplaceRemove() {
        Roster roster = new Roster();
        UUID g = UUID.randomUUID();
        RosterEntry first = entry(g, Optional.of(A), Optional.empty(), 10);
        assertTrue(roster.put(first));
        assertFalse(roster.put(first), "the same entry changes nothing");
        assertEquals(first, roster.get(g).orElseThrow());
        RosterEntry later = first.withSeen(POS, 20);
        assertTrue(roster.put(later));
        assertEquals(later, roster.get(g).orElseThrow());
        assertEquals(1, roster.size());
        assertTrue(roster.remove(g));
        assertFalse(roster.remove(g));
        assertTrue(roster.get(g).isEmpty());
        assertTrue(roster.personal(A).isEmpty());
    }

    @Test
    void strayEntryRemovesTheGuard() {
        Roster roster = new Roster();
        UUID g = UUID.randomUUID();
        roster.put(entry(g, Optional.of(A), Optional.empty(), 10));
        RosterEntry stray = entry(g, Optional.empty(), Optional.empty(), 11);
        assertEquals(GuardKind.STRAY, stray.kind());
        assertTrue(roster.put(stray));
        assertTrue(roster.get(g).isEmpty());
        assertTrue(roster.personal(A).isEmpty() && roster.owned(A).isEmpty());
        assertFalse(roster.put(stray), "a stray never listed changes nothing");
        assertEquals(0, roster.size());
    }

    @Test
    void indexesFollowOwnerAndSettlementChanges() {
        Roster roster = new Roster();
        UUID g = UUID.randomUUID();
        roster.put(entry(g, Optional.of(A), Optional.empty(), 1));
        assertEquals(Set.of(g), ids(roster.personal(A)));

        // Owner A -> B.
        roster.put(entry(g, Optional.of(B), Optional.empty(), 2));
        assertTrue(roster.personal(A).isEmpty() && roster.owned(A).isEmpty());
        assertEquals(Set.of(g), ids(roster.personal(B)));

        // Joins S1: an owned member, no longer personal.
        roster.put(entry(g, Optional.of(B), Optional.of(S1), 3));
        assertTrue(roster.personal(B).isEmpty());
        assertEquals(Set.of(g), ids(roster.owned(B)));
        assertEquals(Set.of(g), ids(roster.members(S1)));

        // Moves to S2.
        roster.put(entry(g, Optional.of(B), Optional.of(S2), 4));
        assertTrue(roster.members(S1).isEmpty());
        assertEquals(Set.of(g), ids(roster.members(S2)));

        // Loses its owner: a village guard of S2.
        roster.put(entry(g, Optional.empty(), Optional.of(S2), 5));
        assertEquals(GuardKind.VILLAGE, roster.get(g).orElseThrow().kind());
        assertTrue(roster.owned(B).isEmpty());
        assertEquals(Set.of(g), ids(roster.members(S2)));

        // Leaves S2 without an owner: a stray, gone.
        roster.put(entry(g, Optional.empty(), Optional.empty(), 6));
        assertTrue(roster.members(S2).isEmpty());
        assertEquals(0, roster.size());
        assertEquals(Set.of(), roster.settlements());
    }

    @Test
    void ownedIsPersonalPlusOwnedMembers() {
        Roster roster = new Roster();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        UUID m1 = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID village = UUID.randomUUID();
        roster.put(entry(p1, Optional.of(A), Optional.empty(), 1));
        roster.put(entry(p2, Optional.of(A), Optional.empty(), 1));
        roster.put(entry(m1, Optional.of(A), Optional.of(S1), 1));
        roster.put(entry(other, Optional.of(B), Optional.of(S1), 1));
        roster.put(entry(village, Optional.empty(), Optional.of(S1), 1));

        Set<UUID> union = new HashSet<>(ids(roster.personal(A)));
        union.addAll(ids(roster.members(S1).stream().filter(e -> e.owner().equals(Optional.of(A))).toList()));
        assertEquals(Set.of(p1, p2), ids(roster.personal(A)));
        assertEquals(union, ids(roster.owned(A)));
        assertEquals(Set.of(p1, p2, m1), ids(roster.owned(A)));
        assertEquals(Set.of(m1, other, village), ids(roster.members(S1)));
    }

    @Test
    void removeSettlementKeepsOwnedAsPersonal() {
        Roster roster = new Roster();
        UUID owned = UUID.randomUUID();
        UUID village = UUID.randomUUID();
        UUID elsewhere = UUID.randomUUID();
        roster.put(entry(owned, Optional.of(A), Optional.of(S1), 1));
        roster.put(entry(village, Optional.empty(), Optional.of(S1), 1));
        roster.put(entry(elsewhere, Optional.empty(), Optional.of(S2), 1));

        assertTrue(roster.removeSettlement(S1));
        assertTrue(roster.members(S1).isEmpty());
        RosterEntry personal = roster.get(owned).orElseThrow();
        assertEquals(GuardKind.PERSONAL, personal.kind());
        assertEquals(0L, personal.memberSince(), "no member date without a settlement");
        assertEquals(Set.of(owned), ids(roster.personal(A)));
        assertTrue(roster.get(village).isEmpty(), "an unowned member leaves the roster");
        assertEquals(Set.of(elsewhere), ids(roster.members(S2)), "other settlements untouched");
        assertFalse(roster.removeSettlement(S1), "nothing left to change");
    }

    @Test
    void removeUnownedOfKeepsOwnedMembers() {
        Roster roster = new Roster();
        UUID owned = UUID.randomUUID();
        UUID village = UUID.randomUUID();
        UUID elsewhere = UUID.randomUUID();
        roster.put(entry(owned, Optional.of(A), Optional.of(S1), 1));
        roster.put(entry(village, Optional.empty(), Optional.of(S1), 1));
        roster.put(entry(elsewhere, Optional.empty(), Optional.of(S2), 1));

        assertTrue(roster.removeUnownedOf(S1));
        assertEquals(Set.of(owned), ids(roster.members(S1)), "the owned member waits for its guard to load");
        assertTrue(roster.personal(A).isEmpty(), "and is no personal guard yet");
        assertTrue(roster.get(village).isEmpty(), "an unowned member leaves the roster");
        assertEquals(Set.of(elsewhere), ids(roster.members(S2)), "other settlements untouched");
        assertFalse(roster.removeUnownedOf(S1), "nothing left to change");
    }

    @Test
    void pruneDropsOnlyStaleUnloaded() {
        Roster roster = new Roster();
        UUID staleGone = UUID.randomUUID();
        UUID staleLoaded = UUID.randomUUID();
        UUID fresh = UUID.randomUUID();
        UUID boundary = UUID.randomUUID();
        long now = 10_000;
        long stale = 1_000;
        roster.put(entry(staleGone, Optional.of(A), Optional.empty(), now - stale - 1));
        roster.put(entry(staleLoaded, Optional.of(A), Optional.empty(), now - stale - 1));
        roster.put(entry(fresh, Optional.of(A), Optional.empty(), now - 5));
        roster.put(entry(boundary, Optional.of(A), Optional.empty(), now - stale));

        assertEquals(1, roster.prune(now, stale, staleLoaded::equals));
        assertTrue(roster.get(staleGone).isEmpty());
        assertTrue(roster.get(staleLoaded).isPresent(), "loaded guards are never forgotten");
        assertTrue(roster.get(fresh).isPresent());
        assertTrue(roster.get(boundary).isPresent(), "exactly staleTicks old is kept");
        assertEquals(Set.of(staleLoaded, fresh, boundary), ids(roster.personal(A)));
    }

    @Test
    void longNamesAreCut() {
        String name = "x".repeat(40);
        RosterEntry e = new RosterEntry(UUID.randomUUID(), name, Optional.of(A), Optional.empty(), GuardRole.HOME,
                Optional.empty(), POS, 0, 0, false, false);
        assertEquals(RosterEntry.MAX_NAME, e.name().length());
    }

    private static RosterEntry recruited(UUID owner, Optional<UUID> settlement, UUID origin) {
        return new RosterEntry(UUID.randomUUID(), "", Optional.ofNullable(owner), settlement, GuardRole.STAY, Optional.empty(), POS, 1,
                settlement.isPresent() ? 7L : 0L, false, false, Optional.of(origin));
    }

    @Test
    void ownedFromCountsPersonalAndOwnedMembers() {
        Roster roster = new Roster();
        roster.put(recruited(A, Optional.empty(), S1));          // personal, from S1
        roster.put(recruited(A, Optional.of(S2), S1));           // owned member of S2, from S1
        roster.put(recruited(A, Optional.empty(), S2));          // personal, from S2
        roster.put(recruited(B, Optional.empty(), S1));          // another player's
        roster.put(recruited(null, Optional.of(S1), S1));        // released back to S1: unowned
        roster.put(entry(UUID.randomUUID(), Optional.of(A), Optional.empty(), 1)); // converted: no origin
        RosterEntry stray = recruited(A, Optional.empty(), S1);
        roster.put(stray);
        roster.put(new RosterEntry(stray.guard(), "", Optional.empty(), Optional.empty(), GuardRole.UNASSIGNED, Optional.empty(), POS, 2,
                0L, false, false, Optional.of(S1)));            // released to a stray: off the roster
        assertEquals(2, roster.ownedFrom(A, S1));
        assertEquals(1, roster.ownedFrom(A, S2));
        assertEquals(1, roster.ownedFrom(B, S1));
        assertEquals(0, roster.ownedFrom(B, S2));
        assertEquals(0, roster.ownedFrom(UUID.randomUUID(), S1));
    }

    private static RosterEntry placed(UUID guard, Optional<UUID> post, Optional<UUID> route, long lastSeen) {
        return new RosterEntry(guard, "", Optional.of(A), Optional.empty(), GuardRole.POST, Optional.empty(), POS, lastSeen, 0L,
                false, false, Optional.empty(), post, route, Optional.empty());
    }

    @Test
    void pruneKeepsEntriesThatHoldAnExistingPostOrRouteWithTheirNumber() {
        Roster roster = new Roster();
        UUID post = UUID.randomUUID();
        UUID route = UUID.randomUUID();
        UUID heldPost = UUID.randomUUID();
        UUID heldRoute = UUID.randomUUID();
        UUID gonePost = UUID.randomUUID();
        UUID free = UUID.randomUUID();
        long now = 10_000;
        roster.put(placed(heldPost, Optional.of(post), Optional.empty(), 0));
        roster.put(placed(heldRoute, Optional.empty(), Optional.of(route), 0));
        roster.put(placed(gonePost, Optional.of(UUID.randomUUID()), Optional.empty(), 0));
        roster.put(placed(free, Optional.empty(), Optional.empty(), 0));
        int numberBefore = roster.number(heldPost);

        int gone = roster.prune(now, 1_000, id -> false,
                e -> e.post().filter(post::equals).isPresent() || e.route().filter(route::equals).isPresent());
        assertEquals(2, gone);
        assertTrue(roster.get(heldPost).isPresent() && roster.get(heldRoute).isPresent(), "held entries stay");
        assertTrue(roster.get(gonePost).isEmpty() && roster.get(free).isEmpty(), "free or gone-post entries go");
        assertEquals(numberBefore, roster.number(heldPost), "the number is kept");
    }

    @Test
    void pruneKeepsLoadedEvenWithoutAPlace() {
        Roster roster = new Roster();
        UUID loaded = UUID.randomUUID();
        roster.put(placed(loaded, Optional.empty(), Optional.empty(), 0));
        assertEquals(0, roster.prune(10_000, 1_000, loaded::equals, e -> false));
    }
}
