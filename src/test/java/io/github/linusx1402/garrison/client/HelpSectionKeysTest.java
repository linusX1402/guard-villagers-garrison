package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The section classes name their lang keys as string literals (t("rank.earn"), K + "orders.craft"), so the check reads the
 * sources: every key used exists in en_us.json, and the rewritten sections (rank, settlements, ownership, guards) leave no
 * unused key behind.
 */
class HelpSectionKeysTest {
    private static final String SECTIONS_DIR = "src/main/java/io/github/linusx1402/garrison/client/screen/help/sections";
    private static final Pattern USE = Pattern.compile("(?:\\bt\\(|K \\+ |\\? |: )\"([a-z_.]+)\"");
    /** A row(host, x, y, w, icon, "key", ...) helper call: the key and its "key.label" are both used. */
    private static final Pattern ROW = Pattern.compile("\\brow\\([^\"\\n]*?\"([a-z_.]+)\"");

    /** The sections folder, found by climbing from the compiled test classes to the project root (the working directory varies). */
    private static Path sections() throws Exception {
        Path p = Path.of(HelpSectionKeysTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        while (p != null && !Files.isDirectory(p.resolve(SECTIONS_DIR))) p = p.getParent();
        if (p == null) throw new IllegalStateException("project root not found");
        return p.resolve(SECTIONS_DIR);
    }

    private static JsonObject lang() throws Exception {
        try (InputStream in = HelpSectionKeysTest.class.getResourceAsStream("/assets/guardvillagersgarrison/lang/en_us.json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static Set<String> keysIn(Path file) throws Exception {
        Set<String> keys = new HashSet<>();
        Matcher m = USE.matcher(Files.readString(file));
        while (m.find()) if (!m.group(1).endsWith(".")) keys.add(m.group(1)); // "roles." + name is built at runtime
        Matcher r = ROW.matcher(Files.readString(file));
        while (r.find()) {
            keys.add(r.group(1));
            keys.add(r.group(1) + ".label");
        }
        return keys;
    }

    @Test
    void everyKeyUsedBySectionsExists() throws Exception {
        JsonObject lang = lang();
        List<String> missing = new ArrayList<>();
        try (Stream<Path> files = Files.list(sections())) {
            for (Path f : files.filter(p -> p.toString().endsWith("Section.java")).toList()) {
                for (String key : keysIn(f)) {
                    if (!lang.has(HelpKeys.LANG_PREFIX + key)) missing.add(f.getFileName() + ": " + key);
                }
            }
        }
        assertTrue(missing.isEmpty(), "lang keys missing: " + missing);
    }

    @Test
    void rewrittenSectionsLeaveNoUnusedKeys() throws Exception {
        Set<String> used = new HashSet<>();
        try (Stream<Path> files = Files.list(sections())) {
            for (Path f : files.filter(p -> p.toString().endsWith("Section.java")).toList()) used.addAll(keysIn(f));
        }
        List<String> unused = new ArrayList<>();
        for (String full : lang().keySet()) {
            if (!full.startsWith(HelpKeys.LANG_PREFIX)) continue;
            String key = full.substring(HelpKeys.LANG_PREFIX.length());
            boolean rewritten = key.matches("(rank|settlements|ownership|guards|getting|personal|orders|sending|mounted|roles|states|about|trust)\\..*")
                    && !key.matches("roles\\.(home|stay|area|post|patrol)"); // those five are built from the role name at runtime
            if (rewritten && !used.contains(key)) unused.add(key);
        }
        assertTrue(unused.isEmpty(), "unused help keys: " + unused);
    }
}
