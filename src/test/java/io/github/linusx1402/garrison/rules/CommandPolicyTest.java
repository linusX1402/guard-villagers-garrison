package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CommandPolicyTest {
    static final UUID ME = UUID.randomUUID(), OTHER = UUID.randomUUID();

    /** How the acting player relates to the guard's stored owner. */
    enum Relation { OWNER, TRUSTED, NOT_TRUSTED, NO_OWNER }

    /**
     * The spec table (Phase 3 "Authority", made exhaustive in M3b-S1), written out as data, independent of the
     * implementation. Keys are "kind/relation/rank"; a missing key means no orders.
     */
    private static final Map<String, Set<String>> TABLE = Map.ofEntries(
            Map.entry("VILLAGE/*/rank", Set.of("STAY", "HOME", "ASSIGN", "RENAME")),
            Map.entry("OWNED/OWNER/rank", Set.of("FOLLOW", "STAY", "HOME", "ASSIGN", "RENAME", "RELEASE")),
            Map.entry("OWNED/OWNER/none", Set.of("FOLLOW", "STAY", "HOME")),
            Map.entry("OWNED/TRUSTED/rank", Set.of("FOLLOW", "STAY", "HOME", "ASSIGN", "RENAME", "RELEASE")));

    private static boolean expected(GuardKind kind, Relation relation, boolean rank, Order order) {
        String k = switch (kind) {
            case STRAY -> "STRAY";
            case VILLAGE -> "VILLAGE";
            case PERSONAL, SETTLEMENT_OWNED -> "OWNED";
        };
        // An owned kind without an owner is inconsistent and gets nothing.
        if (k.equals("OWNED") && relation == Relation.NO_OWNER) return false;
        String r = k.equals("OWNED") ? relation.name() : "*";
        return TABLE.getOrDefault(k + "/" + r + "/" + (rank ? "rank" : "none"), Set.of()).contains(order.name());
    }

    /** The stored owner the call gets: unowned kinds have none, whatever the relation. */
    private static Optional<UUID> owner(GuardKind kind, Relation relation) {
        if (!kind.isOwned() || relation == Relation.NO_OWNER) return Optional.empty();
        return Optional.of(relation == Relation.OWNER ? ME : OTHER);
    }

    @Test void exhaustiveTable() {
        int checked = 0;
        for (GuardKind kind : GuardKind.values()) {
            for (Relation relation : Relation.values()) {
                for (boolean rank : new boolean[] {false, true}) {
                    Optional<UUID> owner = owner(kind, relation);
                    boolean trusted = relation == Relation.TRUSTED;
                    int bits = CommandPolicy.allowed(kind, ME, rank, owner, trusted);
                    for (Order order : Order.values()) {
                        boolean want = expected(kind, relation, rank, order);
                        String where = kind + " " + relation + " rank=" + rank + " " + order;
                        assertEquals(want, CommandPolicy.mayOrder(order, kind, ME, rank, owner, trusted), where);
                        assertEquals(want, order.in(bits), "allowed() bit: " + where);
                        checked++;
                    }
                }
            }
        }
        assertEquals(GuardKind.values().length * Relation.values().length * 2 * Order.values().length, checked);
    }

    @Test void trustWithoutRankGivesNothing() {
        for (GuardKind kind : new GuardKind[] {GuardKind.PERSONAL, GuardKind.SETTLEMENT_OWNED}) {
            assertEquals(0, CommandPolicy.allowed(kind, ME, false, Optional.of(OTHER), true));
        }
    }

    @Test void strayAndVillageEdges() {
        assertEquals(0, CommandPolicy.allowed(GuardKind.STRAY, ME, true, Optional.empty(), true), "a stray takes no orders");
        int village = CommandPolicy.allowed(GuardKind.VILLAGE, ME, true, Optional.empty(), false);
        assertFalse(Order.FOLLOW.in(village), "village guards never follow");
        assertFalse(Order.RELEASE.in(village), "an unowned guard has nothing to release");
        assertTrue(Order.STAY.in(village) && Order.HOME.in(village) && Order.ASSIGN.in(village) && Order.RENAME.in(village));
        assertEquals(0, CommandPolicy.allowed(GuardKind.VILLAGE, ME, false, Optional.empty(), false), "no rank, no orders");
    }

    @Test void orderBitsAndKinds() {
        assertEquals(0b111111, CommandPolicy.SIMPLE_ORDERS | CommandPolicy.FULL_ORDERS);
        assertEquals(0, CommandPolicy.SIMPLE_ORDERS & CommandPolicy.FULL_ORDERS);
        for (Order o : Order.values()) {
            assertEquals(o.kind() == CommandKind.SIMPLE, (o.bit() & CommandPolicy.SIMPLE_ORDERS) != 0, o.name());
        }
    }

    @Test void territoryEditing() {
        assertTrue(CommandPolicy.mayEditTerritory(ME, true, ME, false));
        assertTrue(CommandPolicy.mayEditTerritory(ME, true, OTHER, true));
        assertFalse(CommandPolicy.mayEditTerritory(ME, true, OTHER, false));
        assertFalse(CommandPolicy.mayEditTerritory(ME, false, ME, true));
        assertFalse(CommandPolicy.mayEditTerritory(ME, false, OTHER, true));
    }

    @Test void rankEarning() {
        assertTrue(CommandPolicy.mayEarnRank(100, 100, true, 0, 25));
        assertTrue(CommandPolicy.mayEarnRank(100, 100, false, 25, 25));
        assertFalse(CommandPolicy.mayEarnRank(99.9, 100, true, 99, 25));
        assertFalse(CommandPolicy.mayEarnRank(500, 100, false, 24, 25));
    }
}
