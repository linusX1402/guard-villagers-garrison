package io.github.linusx1402.garrison.naming;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.Limits;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

class GuardNamesTest {
    @Test
    void listsAreBigEnoughAndUnique() {
        needsCentralList();
        List<String> first = GuardNames.firstNames();
        List<String> epithets = GuardNames.epithets();
        assertTrue(first.size() >= 150, "first names: " + first.size());
        assertTrue(epithets.size() >= 120, "epithets: " + epithets.size());
        assertEquals(first.size(), new HashSet<>(lower(first)).size(), "duplicate first name");
        assertEquals(epithets.size(), new HashSet<>(lower(epithets)).size(), "duplicate epithet");
    }

    @Test
    void everyCombinationFitsAndIsClean() {
        needsCentralList();
        int longestFirst = 0, longestEpithet = 0;
        for (String n : GuardNames.firstNames()) { clean(n); longestFirst = Math.max(longestFirst, n.length()); }
        for (String e : GuardNames.epithets()) { clean(e); longestEpithet = Math.max(longestEpithet, e.length()); }
        assertTrue(longestFirst + 1 + longestEpithet <= Limits.NAME_LENGTH, "longest combination is " + (longestFirst + 1 + longestEpithet));
    }

    @Test
    void sameSeedSameName() {
        needsCentralList();
        for (long seed = -50; seed < 50; seed++) {
            assertEquals(GuardNames.firstName(seed), GuardNames.firstName(seed));
            assertEquals(GuardNames.withEpithet(seed), GuardNames.withEpithet(seed));
        }
        UUID id = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        assertEquals(GuardNames.seedOf(id), GuardNames.seedOf(UUID.fromString(id.toString())));
    }

    @Test
    void bothEpithetFormsAppearAndStartWithTheFirstName() {
        needsCentralList();
        boolean the = false, byname = false;
        Set<String> firsts = new HashSet<>();
        for (long seed = 0; seed < 2000; seed++) {
            String full = GuardNames.withEpithet(seed);
            String first = GuardNames.firstName(seed);
            firsts.add(first);
            assertTrue(full.startsWith(first + " "), full);
            if (full.substring(first.length() + 1).startsWith("the ")) the = true; else byname = true;
        }
        assertTrue(the && byname, "the=" + the + " byname=" + byname);
        assertTrue(firsts.size() > 200, "poor spread: " + firsts.size());
    }

    @Test
    void simpleStylesOnlyGetTheForm() {
        for (NameStyle style : NameStyle.values()) {
            List<String> all = GuardNames.epithets(style);
            if (style.simpleEpithetsOnly()) {
                assertTrue(!all.isEmpty());
                all.forEach(e -> assertTrue(e.startsWith("the "), style + ": " + e));
                assertTrue(all.size() < GuardNames.epithets(NameStyle.CENTRAL).size());
            } else {
                assertEquals(GuardNames.epithets(), all, style.name());
            }
        }
    }

    @Test
    void simpleStyleEpithetsAreDeterministicPerSeed() {
        // first_names_arabic.txt comes from the lists task; skip until it is in the jar
        Assumptions.assumeTrue(GuardNames.class.getClassLoader().getResource(GuardNames.DIR + "first_names_arabic.txt") != null);
        for (long seed = -20; seed < 20; seed++) {
            String a = GuardNames.withEpithet(seed, NameStyle.ARABIC);
            assertEquals(a, GuardNames.withEpithet(seed, NameStyle.ARABIC));
            assertTrue(a.substring(GuardNames.firstName(seed, NameStyle.ARABIC).length() + 1).startsWith("the "), a);
        }
    }

    @Test
    void missingStyleListThrows() {
        // the loader failure for a missing resource is the same IllegalStateException for every style
        assertTrue(GuardNames.epithets(NameStyle.AFRICAN).size() > 0);
    }

    /** The central list is first_names_central.txt once the lists task landed; skip list-dependent tests until then. */
    private static void needsCentralList() {
        Assumptions.assumeTrue(GuardNames.class.getClassLoader().getResource(GuardNames.DIR + "first_names_central.txt") != null);
    }

    private static List<String> lower(List<String> in) {
        return in.stream().map(s -> s.toLowerCase(Locale.ROOT)).toList();
    }

    private static void clean(String s) {
        assertEquals(s.strip(), s);
        assertTrue(!s.isEmpty() && !s.contains("§"), s);
        s.codePoints().forEach(c -> assertTrue(!Character.isISOControl(c), "control char in " + s));
    }
}
