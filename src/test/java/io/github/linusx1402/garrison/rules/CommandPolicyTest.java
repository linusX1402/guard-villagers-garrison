package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CommandPolicyTest {
    static final UUID ME = UUID.randomUUID(), OTHER = UUID.randomUUID();
    private static final Optional<UUID> MINE = Optional.of(ME), THEIRS = Optional.of(OTHER);

    /** A guard outside any settlement context: personal guards and strays do not read the settlement flags. */
    private static boolean personal(Order o, boolean rank, Optional<UUID> owner, boolean trusted) {
        return CommandPolicy.mayOrder(o, GuardKind.PERSONAL, ME, rank, owner, trusted, false, false, false);
    }

    private static boolean village(Order o, boolean manages) {
        return CommandPolicy.mayOrder(o, GuardKind.VILLAGE, ME, manages, Optional.empty(), false, manages, false, false);
    }

    private static boolean member(Order o, boolean rank, Optional<UUID> owner, boolean trusted, boolean manages,
                                  boolean settlementOwned, boolean mayRemove) {
        return CommandPolicy.mayOrder(o, GuardKind.SETTLEMENT_OWNED, ME, rank, owner, trusted, manages, settlementOwned, mayRemove);
    }

    @Test void personalTable() {
        for (Order o : Order.values()) {
            boolean simple = o.kind() == CommandKind.SIMPLE;
            boolean ownNoRank = simple || o == Order.RENAME || o == Order.RELEASE;
            assertEquals(ownNoRank, personal(o, false, MINE, false), "own, no rank " + o);
            assertTrue(personal(o, true, MINE, false), "own, rank " + o);
            assertEquals(o != Order.RELEASE, personal(o, true, THEIRS, true), "trusted with rank: all but dismissing " + o);
            assertEquals(o != Order.RELEASE, personal(o, false, THEIRS, true), "trusted without rank: the same " + o);
            assertFalse(personal(o, true, THEIRS, false), "not trusted " + o);
            assertFalse(personal(o, true, Optional.empty(), false), "no owner " + o);
        }
    }

    @Test void strayGetsNothing() {
        for (Order o : Order.values()) {
            assertFalse(CommandPolicy.mayOrder(o, GuardKind.STRAY, ME, true, Optional.empty(), true, true, true, true), o.name());
        }
    }

    @Test void villageGuardFollowsTheSettlementRule() {
        for (Order o : Order.values()) {
            boolean excluded = o == Order.FOLLOW || o == Order.RELEASE || o == Order.CAMP || o == Order.MOUNT;
            assertEquals(!excluded, village(o, true), "manager " + o);
            assertFalse(village(o, false), "not a manager " + o);
        }
        // Rank alone gives nothing in an owned settlement: the caller passes manages=false then.
        assertFalse(CommandPolicy.mayOrder(Order.STAY, GuardKind.VILLAGE, ME, true, Optional.empty(), false, false, true, false));
    }

    @Test void memberInAnOwnedSettlement() {
        for (boolean mayRemove : new boolean[] {false, true}) {
            for (Order o : Order.values()) {
                String w = o + " mayRemove=" + mayRemove;
                if (o == Order.CAMP) {
                    assertFalse(member(o, true, MINE, false, true, true, mayRemove), "camp " + w);
                    continue;
                }
                // Another player's guard: managers need no rank, personal trust gives nothing.
                boolean otherManager = o != Order.RELEASE || mayRemove;
                assertEquals(otherManager, member(o, false, THEIRS, false, true, true, mayRemove), "manager, no rank " + w);
                assertFalse(member(o, true, THEIRS, true, false, true, mayRemove), "trusted commander, not a manager " + w);
                // The guard's own player: release always, the rest only as a manager.
                assertEquals(o == Order.RELEASE, member(o, true, MINE, false, false, true, mayRemove), "own, not a manager " + w);
                assertTrue(member(o, false, MINE, false, true, true, mayRemove), "own manager " + w);
            }
        }
    }

    @Test void memberInAnUnownedSettlement() {
        for (Order o : Order.values()) {
            boolean simple = o.kind() == CommandKind.SIMPLE;
            if (o == Order.CAMP) {
                assertFalse(member(o, true, MINE, false, true, false, false), "camp");
                continue;
            }
            // Own player as before, release without the rank now too.
            assertEquals(simple || o == Order.RELEASE, member(o, false, MINE, false, false, false, false), "own no rank " + o);
            assertTrue(member(o, true, MINE, false, true, false, false), "own rank " + o);
            // A commander manages, trusted or not; release only with the config; no rank: nothing.
            assertEquals(o != Order.RELEASE, member(o, true, THEIRS, false, true, false, false), "stranger commander " + o);
            assertEquals(o != Order.RELEASE, member(o, true, THEIRS, true, true, false, false), "trusted commander " + o);
            assertTrue(member(o, true, THEIRS, false, true, false, true), "stranger commander, config on " + o);
            assertFalse(member(o, false, THEIRS, true, false, false, false), "trusted, no rank " + o);
        }
    }

    @Test void memberWithoutOwnerIsRefused() {
        for (Order o : Order.values()) assertFalse(member(o, true, Optional.empty(), false, true, true, true), o.name());
    }

    @Test void takeOut() {
        GuardKind m = GuardKind.SETTLEMENT_OWNED;
        assertTrue(CommandPolicy.mayTakeOut(m, ME, MINE, false, false), "own player, even blacklisted or without rank");
        assertTrue(CommandPolicy.mayTakeOut(m, ME, MINE, false, true));
        assertFalse(CommandPolicy.mayTakeOut(m, ME, THEIRS, true, false), "manager, config off");
        assertTrue(CommandPolicy.mayTakeOut(m, ME, THEIRS, true, true), "manager, config on");
        assertFalse(CommandPolicy.mayTakeOut(m, ME, THEIRS, false, true), "stranger, config on");
        assertFalse(CommandPolicy.mayTakeOut(GuardKind.PERSONAL, ME, MINE, true, true), "personal guards are not taken out");
        assertFalse(CommandPolicy.mayTakeOut(GuardKind.VILLAGE, ME, Optional.empty(), true, true));
        assertFalse(CommandPolicy.mayTakeOut(m, ME, Optional.empty(), true, true));
    }

    @Test void allowedMatchesMayOrder() {
        for (boolean rank : new boolean[] {false, true}) {
            for (boolean manages : new boolean[] {false, true}) {
                for (boolean owned : new boolean[] {false, true}) {
                    for (boolean remove : new boolean[] {false, true}) {
                        for (GuardKind kind : GuardKind.values()) {
                            for (Optional<UUID> owner : new Optional[] {MINE, THEIRS, Optional.<UUID>empty()}) {
                                int bits = CommandPolicy.allowed(kind, ME, rank, owner, true, manages, owned, remove);
                                for (Order o : Order.values()) {
                                    assertEquals(CommandPolicy.mayOrder(o, kind, ME, rank, owner, true, manages, owned, remove), o.in(bits));
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test void mountFollowsFollow() {
        assertTrue(Order.MOUNT.in(CommandPolicy.SIMPLE_ORDERS));
        assertFalse(village(Order.MOUNT, true), "village guard");
        assertTrue(personal(Order.MOUNT, false, MINE, false), "owner without rank");
        assertTrue(member(Order.MOUNT, false, THEIRS, false, true, true, false), "manager of an owned settlement");
        assertTrue(personal(Order.MOUNT, false, THEIRS, true), "trusted without rank");
    }

    @Test void orderBitsAndKinds() {
        assertEquals(0b11111111, CommandPolicy.SIMPLE_ORDERS | CommandPolicy.FULL_ORDERS);
        assertEquals(0, CommandPolicy.SIMPLE_ORDERS & CommandPolicy.FULL_ORDERS);
        for (Order o : Order.values()) {
            assertEquals(o.kind() == CommandKind.SIMPLE, (o.bit() & CommandPolicy.SIMPLE_ORDERS) != 0, o.name());
        }
    }

    @Test void campOrder() {
        assertTrue(personal(Order.CAMP, false, MINE, false), "owner without rank");
        assertTrue(personal(Order.CAMP, true, THEIRS, true), "trusted with rank");
        assertTrue(personal(Order.CAMP, false, THEIRS, true), "trusted without rank");
        assertFalse(personal(Order.CAMP, true, THEIRS, false), "not trusted");
        assertFalse(village(Order.CAMP, true), "village guard");
        assertFalse(member(Order.CAMP, true, MINE, false, true, true, true), "settlement member");
        assertTrue(Order.CAMP.in(CommandPolicy.SIMPLE_ORDERS));
    }

    @Test void rankEarning() {
        assertTrue(CommandPolicy.mayEarnRank(100, 100, true, 0, 25));
        assertTrue(CommandPolicy.mayEarnRank(100, 100, false, 25, 25));
        assertFalse(CommandPolicy.mayEarnRank(99.9, 100, true, 99, 25));
        assertFalse(CommandPolicy.mayEarnRank(500, 100, false, 24, 25));
    }
}
