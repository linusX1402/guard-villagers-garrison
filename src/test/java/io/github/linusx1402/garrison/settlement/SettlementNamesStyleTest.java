package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.naming.NameStyle;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SettlementNamesStyleTest {
    /** Captured from the generator before styles existed: id, try 0, try 1, try 5. */
    private static final String[][] GOLDEN = {
            {"12345678-9abc-def0-0fed-cba987654321", "Talheide", "Groß Wolfsfeld", "Mooskirchen"},
            {"2468acf1-3579-bde0-0fed-cba987656210", "Waldleben", "Eisenheide", "Burgtal"},
            {"369d0369-d036-9cd0-0fed-cba9876580ff", "Friedgrund", "Grünburg", "Schwarzrode"},
            {"48d159e2-6af3-7bc0-0fed-cba987659fee", "Schwanenhof", "Ochsenkirchen", "Unter-Rabenfeld"},
            {"5b05b05b-05b0-5ab0-0fed-cba98765bedd", "Mühlhorst", "Buchenleben", "Unter-Birkental"},
            {"6d3a06d3-a06d-39a0-0fed-cba98765ddcc", "Kupferborn", "Altburg", "Rosenhöh"},
            {"7f6e5d4c-3b2a-1890-0fed-cba98765fcbb", "Friedau", "Sonnenkirchen", "Lerchenfeld"},
            {"91a2b3c4-d5e6-f780-0fed-cba987661baa", "Lauterfurt", "Eisenfurt", "Talberg"},
            {"a3d70a3d-70a3-d670-0fed-cba987663a99", "Lauterberg", "Schöningen", "Talfurt"},
            {"b60b60b6-0b60-b560-0fed-cba987665988", "Berghof", "Unter-Birkenborn", "Unter-Hollental"},
            {"c83fb72e-a61d-9450-0fed-cba987667877", "Mühlried", "Birkenstadt", "Dorningen"},
            {"da740da7-40da-7340-0fed-cba987669766", "Nieder-Lindenheide", "Groß Ochsenhöh", "Silberwang"},
    };

    @Test
    void centralNamesAreUnchanged() {
        for (String[] row : GOLDEN) {
            UUID id = UUID.fromString(row[0]);
            assertEquals(row[1], SettlementNames.generate(id, 0));
            assertEquals(row[2], SettlementNames.generate(id, 1));
            assertEquals(row[3], SettlementNames.generate(id, 5));
            assertEquals(row[1], SettlementNames.generate(id, 0, NameStyle.CENTRAL));
            assertEquals(row[1], SettlementNames.unique(id, NameStyle.CENTRAL, k -> false));
        }
    }

    @Test
    void everyStyleGivesVariedShortPlainNames() {
        java.util.Random random = new java.util.Random(77);
        for (NameStyle style : NameStyle.values()) {
            Set<String> distinct = new HashSet<>();
            for (int i = 0; i < 1000; i++) {
                UUID id = new UUID(random.nextLong(), random.nextLong());
                String name = SettlementNames.generate(id, 0, style);
                assertTrue(name.length() <= Limits.NAME_LENGTH, style + ": " + name);
                assertTrue(name.matches("[\\p{L}][\\p{L} \\-]*"), style + ": " + name);
                assertEquals(name, SettlementNames.generate(id, 0, style), "deterministic");
                distinct.add(name);
            }
            assertTrue(distinct.size() >= 300, style + " only " + distinct.size() + " distinct names");
        }
    }

    @Test
    void plainTablesHoldAtLeast400Pairs() {
        assertTrue(SettlementNames.NORTHERN_PREFIXES.length * SettlementNames.NORTHERN_SUFFIXES.length >= 400);
        assertTrue(SettlementNames.ARABIC_PREFIXES.length * SettlementNames.ARABIC_SUFFIXES.length >= 400);
        assertTrue(SettlementNames.AFRICAN_PREFIXES.length * SettlementNames.AFRICAN_SUFFIXES.length >= 400);
    }

    @Test
    void uniqueNeverRepeatsInAStyle() {
        for (NameStyle style : NameStyle.values()) {
            UUID id = UUID.fromString("12345678-9abc-def0-0fed-cba987654321");
            String first = SettlementNames.unique(id, style, k -> false);
            String second = SettlementNames.unique(id, style, k -> k.equals(io.github.linusx1402.garrison.model.Names.key(first)));
            assertNotEquals(first, second);
        }
    }
}
