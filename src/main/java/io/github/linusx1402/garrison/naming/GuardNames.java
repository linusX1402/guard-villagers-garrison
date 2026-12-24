package io.github.linusx1402.garrison.naming;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Generated guard names from two plain text lists in the mod jar ({@code data/guardvillagersgarrison/guard_names/}), loaded once.
 * Pure Java: the same seed always yields the same name.
 */
public final class GuardNames {
    static final String DIR = "data/guardvillagersgarrison/guard_names/";
    private static volatile List<String> firstNames;
    private static volatile List<String> epithets;

    private GuardNames() {}

    /** A seed that is stable for one guard. */
    public static long seedOf(UUID id) {
        return id.getMostSignificantBits() ^ id.getLeastSignificantBits();
    }

    /** "Hendrik". */
    public static String firstName(long seed) {
        List<String> list = firstNames();
        return list.get(index(seed, list.size()));
    }

    /** "Hendrik the Grim" or "Ulf Crowfoot". */
    public static String withEpithet(long seed) {
        List<String> list = epithets();
        String epithet = list.get(index(seed * 31 + 7, list.size()));
        return firstName(seed) + " " + epithet;
    }

    public static List<String> firstNames() {
        List<String> list = firstNames;
        if (list == null) firstNames = list = load("first_names.txt");
        return list;
    }

    public static List<String> epithets() {
        List<String> list = epithets;
        if (list == null) epithets = list = load("epithets.txt");
        return list;
    }

    /** SplitMix64 finaliser, so neighbouring seeds do not pick neighbouring entries. */
    private static int index(long seed, int size) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        z ^= z >>> 31;
        return (int) Long.remainderUnsigned(z, size);
    }

    private static List<String> load(String file) {
        try (InputStream in = GuardNames.class.getClassLoader().getResourceAsStream(DIR + file)) {
            if (in == null) throw new IllegalStateException("missing resource " + DIR + file);
            List<String> out = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                for (String line; (line = reader.readLine()) != null; ) {
                    line = line.strip();
                    if (!line.isEmpty() && !line.startsWith("#")) out.add(line);
                }
            }
            return List.copyOf(out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
