package io.github.linusx1402.garrison.client.screen.map;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Set;

/** Folder and file names for the terrain memory. Pure. Nothing from outside ever becomes a path part unchecked. */
public final class TerrainFolders {
    private static final int MAX_LEN = 48;
    private static final Set<String> RESERVED = Set.of("con", "prn", "aux", "nul", "clock$", "conin$", "conout$",
            "com0", "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
            "lpt0", "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9");

    private TerrainFolders() {}

    /**
     * A single safe path segment for an address or dimension id: only {@code a-z 0-9 . _ -}, no leading or trailing dot,
     * no reserved Windows name, at most about 57 characters. When anything had to change, a hash of the original is
     * appended so two different inputs do not share a folder.
     */
    public static String safeName(String raw) {
        String in = raw == null ? "" : raw;
        String lower = in.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lower.length() && sb.length() < MAX_LEN; i++) {
            char c = lower.charAt(i);
            boolean ok = c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '-' || c == '_' || c == '.';
            if (c == '.' && (sb.isEmpty() || i + 1 < lower.length() && lower.charAt(i + 1) == '.')) ok = false;
            sb.append(ok ? c : '_');
        }
        while (!sb.isEmpty() && sb.charAt(sb.length() - 1) == '.') sb.setCharAt(sb.length() - 1, '_');
        String base = sb.toString();
        String stem = base.contains(".") ? base.substring(0, base.indexOf('.')) : base;
        boolean changed = !base.equals(in) || base.isEmpty();
        if (RESERVED.contains(stem)) {
            base = "_" + base;
            changed = true;
        }
        if (base.isEmpty()) base = "_";
        return changed ? base + "-" + hash(in) : base;
    }

    private static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 4; i++) sb.append(String.format("%02x", d[i]));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
