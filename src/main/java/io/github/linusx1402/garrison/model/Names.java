package io.github.linusx1402.garrison.model;

import java.text.Normalizer;
import java.util.Collection;

/** What may stand in a territory name, and when two names look the same. Letters of every language are fine. */
public final class Names {
    private Names() {}

    /**
     * The name without characters that cannot be seen but change how the text around them looks: section signs,
     * control, bidi and zero-width characters and blank fillers. Every kind of space becomes a plain one.
     */
    public static String clean(String name) {
        StringBuilder out = new StringBuilder();
        name.codePoints().forEach(c -> {
            if (Character.isSpaceChar(c) || Character.isWhitespace(c)) {
                if (!out.isEmpty() && out.charAt(out.length() - 1) != ' ') out.append(' ');
            } else if (!invisible(c)) {
                out.appendCodePoint(c);
            }
        });
        return out.toString().strip();
    }

    /** Equal for names a reader cannot tell apart by their characters' shape variants, spacing or hidden characters. */
    public static String key(String name) {
        return clean(Normalizer.normalize(clean(name), Normalizer.Form.NFKC));
    }

    /**
     * Like {@link #key}, but also ignoring case: posts, routes and areas of one territory share one namespace in which
     * "Gate" and "gate" are the same name.
     */
    public static String folded(String name) {
        return key(name).toLowerCase(java.util.Locale.ROOT);
    }

    /** "prefix n" for the smallest n from 1 that no name in {@code used} already has (compared like {@link #folded}). */
    public static String lowestFree(String prefix, Collection<String> used) {
        java.util.Set<String> taken = new java.util.HashSet<>();
        for (String u : used) if (u != null) taken.add(folded(u));
        for (int n = 1; ; n++) {
            String candidate = prefix + " " + n;
            if (!taken.contains(folded(candidate))) return candidate;
        }
    }

    /**
     * Like {@link #lowestFree}, but against what is shown: a blank stored name is shown as "prefix n" (1-based
     * position), so the new default must not repeat that either.
     */
    public static String lowestFreeShown(String prefix, java.util.List<String> stored) {
        java.util.List<String> shown = new java.util.ArrayList<>();
        for (int i = 0; i < stored.size(); i++) {
            String n = stored.get(i);
            shown.add(n == null || n.isBlank() ? prefix + " " + (i + 1) : n);
        }
        return lowestFree(prefix, shown);
    }

    private static boolean invisible(int c) {
        int type = Character.getType(c);
        return c == '\u00a7' || type == Character.CONTROL || type == Character.FORMAT || type == Character.SURROGATE
                || c == 0x034F || c == 0x2800 || c == 0x3164 || c == 0xFFA0
                || c >= 0x115F && c <= 0x1160 || c >= 0x17B4 && c <= 0x17B5 || c >= 0x180B && c <= 0x180F
                || c >= 0xFE00 && c <= 0xFE0F || c >= 0xE0000 && c <= 0xE0FFF;
    }
}
