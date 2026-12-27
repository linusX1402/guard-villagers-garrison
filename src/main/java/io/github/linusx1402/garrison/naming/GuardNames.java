package io.github.linusx1402.garrison.naming;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Generated guard names from plain text lists, one first-name list per style in the mod jar ({@code data/guardvillagersgarrison/guard_names/}), loaded once.
 * Pure Java: the same seed always yields the same name.
 */
public final class GuardNames {
    static final String DIR = "data/guardvillagersgarrison/guard_names/";
    private static final Map<NameStyle, List<String>> FIRST = new EnumMap<>(NameStyle.class);
    private static final Map<NameStyle, List<String>> EPITHETS = new EnumMap<>(NameStyle.class);

    private GuardNames() {}

    /** A seed that is stable for one guard. */
    public static long seedOf(UUID id) {
        return id.getMostSignificantBits() ^ id.getLeastSignificantBits();
    }

    /** "Hendrik", central style. */
    public static String firstName(long seed) {
        return firstName(seed, NameStyle.CENTRAL);
    }

    public static String firstName(long seed, NameStyle style) {
        List<String> list = firstNames(style);
        return list.get(index(seed, list.size()));
    }

    /** "Hendrik the Grim" or "Ulf Crowfoot", central style. */
    public static String withEpithet(long seed) {
        return withEpithet(seed, NameStyle.CENTRAL);
    }

    public static String withEpithet(long seed, NameStyle style) {
        List<String> list = epithets(style);
        String epithet = list.get(index(seed * 31 + 7, list.size()));
        return firstName(seed, style) + " " + epithet;
    }

    public static List<String> firstNames() {
        return firstNames(NameStyle.CENTRAL);
    }

    public static List<String> firstNames(NameStyle style) {
        synchronized (FIRST) {
            List<String> list = FIRST.get(style);
            if (list == null) FIRST.put(style, list = load("first_names_" + style.fileSuffix() + ".txt"));
            return list;
        }
    }

    public static List<String> epithets() {
        return epithets(NameStyle.CENTRAL);
    }

    /** Left out of the simple epithets: harmless on a German-like name, insulting on an Arabic or African one. */
    private static final Set<String> NOT_SIMPLE = Set.of("the Black", "the Moor", "the Boar", "the Hound", "the Bastard");

    /** All epithets, or only the fitting "the X" ones for styles that use simple epithets. */
    public static List<String> epithets(NameStyle style) {
        synchronized (EPITHETS) {
            List<String> list = EPITHETS.get(style);
            if (list == null) {
                list = load("epithets.txt");
                if (style.simpleEpithetsOnly()) {
                    list = list.stream().filter(e -> e.startsWith("the ") && !NOT_SIMPLE.contains(e)).toList();
                    if (list.isEmpty()) throw new IllegalStateException("no 'the X' epithets in " + DIR + "epithets.txt");
                }
                EPITHETS.put(style, list);
            }
            return list;
        }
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
