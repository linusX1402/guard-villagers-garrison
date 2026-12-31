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
}
