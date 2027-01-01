package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import io.github.linusx1402.garrison.client.PairRows.Row;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PairRowsTest {
    private record G(int id, Integer partner, boolean front) {}

    private static List<Row<G>> group(G... guards) {
        return PairRows.group(List.of(guards), G::id, g -> Optional.ofNullable(g.partner()), G::front);
    }

    @Test
    void aSingleGuardIsOneSingleRow() {
        var rows = group(new G(1, null, false));
        assertEquals(1, rows.size());
        assertInstanceOf(Row.Single.class, rows.get(0));
    }

    @Test
    void twoGuardsOnACamelAreOnePairWithTheFrontFirst() {
        var rows = group(new G(1, 2, false), new G(2, 1, true));
        assertEquals(1, rows.size());
        Row.Pair<G> pair = assertInstanceOf(Row.Pair.class, rows.get(0));
        assertEquals(2, pair.front().id());
        assertEquals(1, pair.back().id());
    }

    @Test
    void aPairStandsWhereItsFirstMemberStands() {
        var rows = group(new G(5, null, false), new G(1, 2, true), new G(7, null, false), new G(2, 1, false));
        assertEquals(3, rows.size());
        assertEquals(List.of(5), ids(rows.get(0)));
        assertEquals(List.of(1, 2), ids(rows.get(1)));
        assertEquals(List.of(7), ids(rows.get(2)));
    }

    @Test
    void aGuardWhosePartnerIsNotInTheListStaysSingle() {
        var rows = group(new G(1, 99, true), new G(3, null, false));
        assertEquals(2, rows.size());
        assertInstanceOf(Row.Single.class, rows.get(0));
    }

    @Test
    void threeGuardsPairOnlyWhenBothNameEachOther() {
        // 1 and 2 share a camel; 3 claims 1 as partner, but 1 does not name 3: no pair for 3.
        var rows = group(new G(1, 2, true), new G(2, 1, false), new G(3, 1, false));
        assertEquals(2, rows.size());
        assertEquals(List.of(1, 2), ids(rows.get(0)));
        assertEquals(List.of(3), ids(rows.get(1)));
    }

    @Test
    void whenNeitherIsMarkedFrontTheListOrderDecides() {
        var rows = group(new G(4, 8, false), new G(8, 4, false));
        assertEquals(List.of(4, 8), ids(rows.get(0)));
    }

    private static List<Integer> ids(Row<G> row) {
        return row.members().stream().map(G::id).toList();
    }

    private static io.github.linusx1402.garrison.network.PersonalRow personal(java.util.UUID id, java.util.UUID partner) {
        return new io.github.linusx1402.garrison.network.PersonalRow(id, 1, "g", io.github.linusx1402.garrison.model.GuardKind.PERSONAL,
                io.github.linusx1402.garrison.model.GuardRole.STAY, "",
                net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, net.minecraft.core.BlockPos.ZERO), true, 0, false,
                io.github.linusx1402.garrison.network.FollowState.NONE, false, true, true, "", false,
                io.github.linusx1402.garrison.network.GuardAssignment.NONE, true, Optional.ofNullable(partner), "", true);
    }

    @Test
    void personalRowsPairByPartnerUuidAndKeepBothRidersInTheRow() {
        java.util.UUID a = new java.util.UUID(0, 1), b = new java.util.UUID(0, 2), c = new java.util.UUID(0, 3);
        var rows = PairRows.groupPersonal(List.of(personal(a, b), personal(c, null), personal(b, a)));
        assertEquals(2, rows.size());
        assertEquals(List.of(a, b), rows.get(0).members().stream().map(r -> r.guard()).toList());
        assertInstanceOf(Row.Single.class, rows.get(1));
    }

    @Test
    void personalRowWhoseCamelPartnerIsNotListedStaysSingle() {
        java.util.UUID a = new java.util.UUID(0, 1), b = new java.util.UUID(0, 2);
        var rows = PairRows.groupPersonal(List.of(personal(a, b)));
        assertEquals(1, rows.size());
        assertInstanceOf(Row.Single.class, rows.get(0));
    }
}
