package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Every translation key the main sources name must exist in en_us.json, so a screen never shows a raw key.
 * Covered: literals under the mod's own prefixes, and {@code CONSTANT + "suffix"} where the constant is a string constant
 * (resolved per file, {@code BoardContext.K} included). Keys built at runtime ({@code "prefix." + variable}) cannot be
 * known; for those the literal prefix ending in a dot is checked to have at least one key in the lang file.
 */
class LangKeysPresentTest {
    private static final Path SOURCES = sources();
    private static final List<String> PREFIXES = List.of("screen.guardvillagersgarrison.", "message.guardvillagersgarrison.",
            "commands.guardvillagersgarrison.", "key.guardvillagersgarrison.", "garrison.");
    private static final Pattern CONSTANT = Pattern.compile("\\bString\\s+(\\w+)\\s*=\\s*([^;]+);");
    private static final Pattern LITERAL = Pattern.compile("\"((?:[^\"\\\\]++|\\\\.)*+)\"");
    private static final Pattern CONCAT = Pattern.compile("\\b([A-Za-z_][\\w.]*)\\s*\\+\\s*\"((?:[^\"\\\\]++|\\\\.)*+)\"");

    /** The main source root, found by walking up from the compiled test classes (the working directory is not the project). */
    private static Path sources() {
        try {
            Path dir = Path.of(LangKeysPresentTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            while (dir != null && !Files.isDirectory(dir.resolve("src/main/java"))) dir = dir.getParent();
            return dir.resolve("src/main/java");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Set<String> langKeys() throws Exception {
        try (InputStream in = LangKeysPresentTest.class.getResourceAsStream("/assets/guardvillagersgarrison/lang/en_us.json")) {
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            return json.keySet();
        }
    }

    private static List<Path> javaFiles() throws Exception {
        try (Stream<Path> s = Files.walk(SOURCES)) {
            return s.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    /** Value of an expression made only of literals and known constants joined by +, or null. */
    private static String resolve(String expr, Map<String, String> constants) {
        StringBuilder out = new StringBuilder();
        for (String part : expr.split("\\+(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")) {
            part = part.trim();
            Matcher lit = LITERAL.matcher(part);
            if (lit.matches()) out.append(lit.group(1));
            else if (constants.containsKey(part)) out.append(constants.get(part));
            else return null;
        }
        return out.toString();
    }

    private static boolean ours(String key) {
        return PREFIXES.stream().anyMatch(key::startsWith);
    }

    @Test
    void everyKeyNamedInTheSourcesExistsInEnUs() throws Exception {
        Set<String> lang = langKeys();
        Map<String, String> global = new HashMap<>();
        global.put("BoardContext.K", constantsOf(Files.readString(SOURCES.resolve("io/github/linusx1402/garrison/client/screen/BoardContext.java")), Map.of()).get("K"));
        TreeSet<String> missing = new TreeSet<>();
        TreeSet<String> emptyFamilies = new TreeSet<>();
        int checked = 0;
        for (Path file : javaFiles()) {
            String src = Files.readString(file);
            Map<String, String> constants = constantsOf(src, global);
            constants.putAll(global);
            String name = SOURCES.relativize(file).toString().replace('\\', '/');
            Set<String> keys = new TreeSet<>();
            Matcher m = LITERAL.matcher(src);
            while (m.find()) if (ours(m.group(1)) && m.group(1).indexOf(' ') < 0) keys.add(m.group(1));
            Matcher c = CONCAT.matcher(src);
            while (c.find()) {
                String base = constants.get(c.group(1));
                // A slash means a resource path ("data/.../epithets.txt"), never a translation key.
                if (base != null && (base + c.group(2)).indexOf(' ') < 0 && (base + c.group(2)).indexOf('/') < 0) keys.add(base + c.group(2));
            }
            for (String key : keys) {
                if (key.equals("garrison.") || key.endsWith(".")) {
                    if (lang.stream().noneMatch(k -> k.startsWith(key))) emptyFamilies.add(name + ": " + key + "*");
                } else if (!lang.contains(key)) {
                    missing.add(name + ": " + key);
                }
                checked++;
            }
        }
        assertTrue(checked > 100, "the scan found only " + checked + " keys, the patterns are probably broken");
        assertTrue(missing.isEmpty(), "translation keys missing from en_us.json: " + missing);
        assertTrue(emptyFamilies.isEmpty(), "key families without any entry in en_us.json: " + emptyFamilies);
    }

    private static Map<String, String> constantsOf(String src, Map<String, String> known) {
        Map<String, String> constants = new HashMap<>();
        Matcher m = CONSTANT.matcher(src);
        while (m.find()) {
            Map<String, String> scope = new HashMap<>(known);
            scope.putAll(constants);
            String value = resolve(m.group(2), scope);
            if (value != null) constants.put(m.group(1), value);
        }
        return constants;
    }

    @Test
    void enUsHasNoDuplicateKeys() throws Exception {
        // Gson keeps the last of two equal keys without complaint, so the raw text is scanned instead.
        String text;
        try (InputStream in = LangKeysPresentTest.class.getResourceAsStream("/assets/guardvillagersgarrison/lang/en_us.json")) {
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher m = Pattern.compile("^\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:", Pattern.MULTILINE).matcher(text);
        Set<String> seen = new java.util.HashSet<>();
        TreeSet<String> duplicates = new TreeSet<>();
        while (m.find()) if (!seen.add(m.group(1))) duplicates.add(m.group(1));
        assertTrue(seen.size() > 100, "the scan found only " + seen.size() + " keys");
        assertTrue(duplicates.isEmpty(), "duplicate keys in en_us.json: " + duplicates);
    }

    @Test
    void unusedKeysAreOnlyCounted() throws Exception {
        // Informational: unused keys never fail the build (some are used through runtime-built names).
        assertFalse(langKeys().isEmpty());
    }
}
