package io.github.linusx1402.garrison.naming;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Guards the shape of the four per-style first-name lists. */
class NameListsTest {
    private static final List<String> STYLES = List.of("central", "northern", "arabic", "african");
    private static final Pattern NAME = Pattern.compile("[A-Z][a-z]{2,11}");

    private static List<String> lines(String style) throws IOException {
        String path = "/data/guardvillagersgarrison/guard_names/first_names_" + style + ".txt";
        try (InputStream in = NameListsTest.class.getResourceAsStream(path)) {
            assertTrue(in != null, "missing resource " + path);
            return new ArrayList<>(List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")));
        }
    }

    private static List<String> names(String style) throws IOException {
        List<String> out = new ArrayList<>();
        for (String line : lines(style)) {
            String t = line.trim();
            if (!t.isEmpty() && !t.startsWith("#")) {
                out.add(t.replaceFirst("\\|[mfu]$", "")); // the gender mark
            }
        }
        return out;
    }

    @Test
    void everyListHasHeaderEnoughUniqueWellFormedNames() throws IOException {
        for (String style : STYLES) {
            assertTrue(lines(style).get(0).startsWith("#"), style + ": header comment missing");
            List<String> names = names(style);
            assertTrue(names.size() >= 150, style + ": only " + names.size() + " names");
            Set<String> seen = new HashSet<>();
            for (String name : names) {
                assertTrue(NAME.matcher(name).matches(), style + ": bad name '" + name + "'");
                assertTrue(seen.add(name.toLowerCase(Locale.ROOT)), style + ": duplicate '" + name + "'");
            }
        }
    }

    @Test
    void arabicAndAfricanShareNoName() throws IOException {
        Set<String> arabic = new HashSet<>();
        for (String n : names("arabic")) {
            arabic.add(n.toLowerCase(Locale.ROOT));
        }
        for (String n : names("african")) {
            assertFalse(arabic.contains(n.toLowerCase(Locale.ROOT)), "in both lists: " + n);
        }
        assertEquals(arabic.size(), names("arabic").size());
    }
}
