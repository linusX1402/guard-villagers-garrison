package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.Names;
import java.util.HashSet;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class SettlementNamesTest {
    private static final Pattern SHAPE = Pattern.compile("^[A-ZÄÖÜ][a-zäöüß]+(?:[ -][A-ZÄÖÜ][a-zäöüß]+)*(?: [IVX]+)?$");

    @Test
    void sameIdGivesSameNameWhateverTheLocale() {
        UUID id = UUID.fromString("0c6f4f2e-5d0a-4c55-9a1e-7f3b8a2d1e90");
        String first = SettlementNames.generate(id, 0);
        Locale before = Locale.getDefault();
        try {
            for (Locale l : new Locale[] {Locale.ROOT, Locale.GERMANY, Locale.forLanguageTag("tr-TR"), Locale.JAPAN}) {
                Locale.setDefault(l);
                assertEquals(first, SettlementNames.generate(id, 0), "locale " + l);
                assertEquals(first, SettlementNames.unique(id, k -> false));
            }
        } finally {
            Locale.setDefault(before);
        }
        // A fixed id gives a fixed name on every JVM (java.util.Random is specified bit for bit).
        assertEquals("Buchenheide", first);
        assertEquals("Neu Kupferbach", SettlementNames.generate(id, 1));
    }

    @Test
    void manyIdsGiveManyWellFormedNames() {
        Random random = new Random(42);
        Set<String> distinct = new HashSet<>();
        boolean umlaut = false;
        for (int i = 0; i < 10_000; i++) {
            String name = SettlementNames.generate(new UUID(random.nextLong(), random.nextLong()), 0);
            distinct.add(name);
            assertTrue(SHAPE.matcher(name).matches(), name);
            assertTrue(name.length() <= 32, name);
            assertFalse(tripleLetter(name), name);
            if (name.matches(".*[äöüßÄÖÜ].*")) umlaut = true;
        }
        assertTrue(distinct.size() >= 2_000, "distinct names: " + distinct.size());
        assertTrue(umlaut, "some names use umlauts or ß");
    }

    @Test
    void everyTablePairJoinsCleanly() {
        for (String p : SettlementNames.PREFIXES) {
            for (String s : SettlementNames.SUFFIXES) {
                String joined = SettlementNames.join(p, s);
                if (joined == null) continue;
                assertFalse(tripleLetter(joined), joined);
                assertTrue(Character.isUpperCase(joined.charAt(0)), joined);
            }
        }
        assertEquals("Heidau", SettlementNames.join("Heide", "au"));
        assertNull(SettlementNames.join("Mühl", "leben"), "no doubled letter across the join");
        assertNull(SettlementNames.join("Burg", "burg"));
        assertNull(SettlementNames.join("Kirch", "kirchen"));
        assertEquals("Hohenbrück", SettlementNames.join("Hohen", "brück"));
        assertTrue(SettlementNames.PREFIXES.length >= 40 && SettlementNames.SUFFIXES.length >= 30);
    }

    @Test
    void uniquenessTriesFurtherAttemptsThenANumeral() {
        UUID id = UUID.randomUUID();
        String first = SettlementNames.generate(id, 0);
        Set<String> taken = new HashSet<>(Set.of(Names.key(first)));
        String second = SettlementNames.unique(id, taken::contains);
        assertNotEquals(first, second);
        assertEquals(firstFree(id, taken), second);

        // Every attempt taken: the first name with II, then III.
        Set<String> all = new HashSet<>();
        for (int a = 0; a < SettlementNames.ATTEMPTS; a++) all.add(Names.key(SettlementNames.generate(id, a)));
        assertEquals(first + " II", SettlementNames.unique(id, all::contains));
        all.add(Names.key(first + " II"));
        String third = SettlementNames.unique(id, all::contains);
        assertEquals(first + " III", third);
        assertTrue(SHAPE.matcher(third).matches(), third);
        assertEquals("XXXIX", SettlementNames.roman(39));
        assertEquals("XIV", SettlementNames.roman(14));
    }

    private static String firstFree(UUID id, Set<String> taken) {
        for (int a = 0; ; a++) {
            String n = SettlementNames.generate(id, a);
            if (!taken.contains(Names.key(n))) return n;
        }
    }

    private static boolean tripleLetter(String s) {
        String l = s.toLowerCase(Locale.ROOT);
        for (int i = 2; i < l.length(); i++) {
            if (l.charAt(i) == l.charAt(i - 1) && l.charAt(i) == l.charAt(i - 2)) return true;
        }
        return false;
    }
}
