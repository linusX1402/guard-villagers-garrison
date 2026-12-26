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
            Map.entry("OWNED/OWNER/rank", Set.of("FOLLOW", "STAY", "HOME", "ASSIGN", "RENAME", "RELEASE", "CAMP", "MOUNT")),
            Map.entry("OWNED/OWNER/none", Set.of("FOLLOW", "STAY", "HOME", "CAMP", "MOUNT")),
            Map.entry("OWNED/TRUSTED/rank", Set.of("FOLLOW", "STAY", "HOME", "ASSIGN", "RENAME", "RELEASE", "CAMP", "MOUNT")));

    private static boolean expected(GuardKind kind, Relation relation, boolean rank, Order order) {
        String k = switch (kind) {
            case STRAY -> "STRAY";
            case VILLAGE -> "VILLAGE";
            case PERSONAL, SETTLEMENT_OWNED -> "OWNED";
        };
        // An owned kind without an owner is inconsistent and gets nothing.
        if (k.equals("OWNED") && relation == Relation.NO_OWNER) return false;
        // Only personal guards guard a camp (spec Phase 4, M4-S2): a settlement member serves its settlement.
        if (order == Order.CAMP && kind != GuardKind.PERSONAL) return false;
        // P1: the owner of a personal guard renames and dismisses it without the rank; a settlement member keeps the rank rule.
        if (kind == GuardKind.PERSONAL && relation == Relation.OWNER && !rank && (order == Order.RENAME || order == Order.RELEASE)) return true;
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

    @Test void mountFollowsFollow() {
        assertEquals(7, Order.MOUNT.ordinal(), "appended: the older bits are unchanged");
        assertEquals(CommandKind.SIMPLE, Order.MOUNT.kind());
        assertTrue(Order.MOUNT.in(CommandPolicy.SIMPLE_ORDERS));
        assertFalse(CommandPolicy.mayOrder(Order.MOUNT, GuardKind.VILLAGE, ME, true, Optional.empty(), false), "village guard");
        assertFalse(CommandPolicy.mayOrder(Order.MOUNT, GuardKind.STRAY, ME, true, Optional.empty(), true), "stray");
        assertTrue(CommandPolicy.mayOrder(Order.MOUNT, GuardKind.PERSONAL, ME, false, Optional.of(ME), false), "owner without rank");
        assertTrue(CommandPolicy.mayOrder(Order.MOUNT, GuardKind.SETTLEMENT_OWNED, ME, true, Optional.of(OTHER), true), "trusted with rank");
        assertFalse(CommandPolicy.mayOrder(Order.MOUNT, GuardKind.PERSONAL, ME, false, Optional.of(OTHER), true), "trusted without rank");
    }

    @Test void orderBitsAndKinds() {
        assertEquals(0b11111111, CommandPolicy.SIMPLE_ORDERS | CommandPolicy.FULL_ORDERS);
        assertEquals(0, CommandPolicy.SIMPLE_ORDERS & CommandPolicy.FULL_ORDERS);
        for (Order o : Order.values()) {
            assertEquals(o.kind() == CommandKind.SIMPLE, (o.bit() & CommandPolicy.SIMPLE_ORDERS) != 0, o.name());
        }
    }

    /** M4-S2: the camp order. The owner gives it without the rank, a trusted player with it; strays, village and settlement-owned guards never take it. */
    @Test void campOrder() {
        assertTrue(CommandPolicy.mayOrder(Order.CAMP, GuardKind.PERSONAL, ME, false, Optional.of(ME), false), "owner without rank");
        assertTrue(CommandPolicy.mayOrder(Order.CAMP, GuardKind.PERSONAL, ME, true, Optional.of(OTHER), true), "trusted with rank");
        assertFalse(CommandPolicy.mayOrder(Order.CAMP, GuardKind.PERSONAL, ME, false, Optional.of(OTHER), true), "trusted without rank");
        assertFalse(CommandPolicy.mayOrder(Order.CAMP, GuardKind.PERSONAL, ME, true, Optional.of(OTHER), false), "not trusted");
        assertFalse(CommandPolicy.mayOrder(Order.CAMP, GuardKind.STRAY, ME, true, Optional.empty(), true), "stray");
        assertFalse(CommandPolicy.mayOrder(Order.CAMP, GuardKind.VILLAGE, ME, true, Optional.empty(), false), "village guard");
        assertFalse(CommandPolicy.mayOrder(Order.CAMP, GuardKind.SETTLEMENT_OWNED, ME, true, Optional.of(ME), false), "settlement member");
        assertEquals(CommandKind.SIMPLE, Order.CAMP.kind());
        assertTrue(Order.CAMP.in(CommandPolicy.SIMPLE_ORDERS));
        assertEquals(6, Order.CAMP.ordinal(), "appended: the older bits are unchanged");
    }

    /** P1: an owner without the rank renames and dismisses a personal guard, but cannot assign it; a member and a trusted player still need it. */
    @Test void personalOwnerWithoutRank() {
        assertTrue(CommandPolicy.mayOrder(Order.RENAME, GuardKind.PERSONAL, ME, false, Optional.of(ME), false));
        assertTrue(CommandPolicy.mayOrder(Order.RELEASE, GuardKind.PERSONAL, ME, false, Optional.of(ME), false));
        assertFalse(CommandPolicy.mayOrder(Order.ASSIGN, GuardKind.PERSONAL, ME, false, Optional.of(ME), false));
        assertFalse(CommandPolicy.mayOrder(Order.RENAME, GuardKind.SETTLEMENT_OWNED, ME, false, Optional.of(ME), false));
        assertFalse(CommandPolicy.mayOrder(Order.RELEASE, GuardKind.SETTLEMENT_OWNED, ME, false, Optional.of(ME), false));
        assertFalse(CommandPolicy.mayOrder(Order.RELEASE, GuardKind.PERSONAL, ME, false, Optional.of(OTHER), true));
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
