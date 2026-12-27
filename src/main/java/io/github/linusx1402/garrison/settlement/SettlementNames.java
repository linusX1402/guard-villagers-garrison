package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Names;
import io.github.linusx1402.garrison.naming.NameStyle;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Generated settlement names in the style of Germanic and medieval place names ("Hohenbrück", "Ober-Lindenau",
 * "Neu Falkenrode"). Pure: the name depends only on the settlement id and the attempt number, never on the JVM,
 * the locale or a config value. The tables are original word parts written for this mod; they and
 * {@link #ATTEMPTS} are constants of the algorithm, not gameplay numbers (DECISIONS.md, Settlements).
 */
public final class SettlementNames {
    /** Tries with a fresh name before a roman numeral is appended to the first one. */
    public static final int ATTEMPTS = 16;
    /** A generated base name stays this short, so " XXXVIII" still fits {@link Limits#NAME_LENGTH}. */
    static final int BASE_MAX = Limits.NAME_LENGTH - 8;
    /** Out of 100: how many names get a modifier word ("Neu", "Ober-", ...). */
    private static final int MODIFIER_PERCENT = 25;

    static final String[] PREFIXES = {
            "Alt", "Hohen", "Kalt", "Eich", "Weiß", "Rot", "Linden", "Falken", "Birken", "Buchen",
            "Erlen", "Tannen", "Fichten", "Eschen", "Wolfs", "Bären", "Adler", "Raben", "Hirsch", "Fuchs",
            "Schwarz", "Grün", "Gold", "Silber", "Stein", "Kirch", "Mühl", "Burg", "Brunn", "Wald",
            "Berg", "Tal", "Sonnen", "Schön", "Rosen", "Hasel", "Ulmen", "Weiden", "Moos", "Heide",
            "Kreuz", "Königs", "Grafen", "Ritter", "Mark", "Eisen", "Kupfer", "Lauter", "Fried", "Hasen",
            "Ochsen", "Dorn", "Lerchen", "Schwanen", "Hollen", "Wiesen", "Brand", "Sand",
    };

    static final String[] SUFFIXES = {
            "dorf", "brück", "feld", "heim", "hausen", "furt", "rode", "fels", "au", "stein",
            "burg", "berg", "bach", "tal", "wald", "hof", "hagen", "born", "stadt", "weiler",
            "wiese", "grund", "horst", "kirchen", "ingen", "stedt", "büttel", "heide", "bruch", "eck",
            "leben", "höh", "wang", "ried", "moor", "reuth", "mühle", "hütte",
    };

    /** Joined with a space ("Neu Eichfeld"). */
    private static final String[] SPACED = {"Neu", "Groß", "Klein"};
    /** Joined with a hyphen ("Ober-Eichfeld"). */
    private static final String[] HYPHENED = {"Ober", "Unter", "Nieder", "Hinter"};

    /** Word parts of one style; {@code twoWords} joins prefix and suffix with a space instead of writing them together. */
    private record Table(String[] prefixes, String[] suffixes, String[] spaced, String[] hyphened, boolean twoWords) {}

    private static final Table CENTRAL_TABLE = new Table(PREFIXES, SUFFIXES, SPACED, HYPHENED, false);

    static final String[] NORTHERN_PREFIXES = {
            "Nord", "Hav", "Skog", "Fjord", "Storm", "Ulv", "Bjorn", "Orn", "Hjort", "Ravn",
            "Gran", "Furu", "Bjerk", "Eik", "Lyng", "Sno", "Fros", "Kald", "Stein", "Berg",
            "Elv", "Strand", "Vind", "Sol", "Hvit", "Svart", "Gra", "Lang", "Brede", "Hoy",
            "Lunde", "Aske", "Hasle", "Rogn", "Mose", "Myr", "Smed", "Kong", "Jarl", "Vester",
            "Kvit", "Raud", "Ask", "Fisk", "Sild", "Torv",
    };
    static final String[] NORTHERN_SUFFIXES = {
            "vik", "by", "holm", "stad", "vang", "dal", "fjord", "berg", "ness", "lund",
            "havn", "sund", "rud", "set", "heim", "fors", "haug", "bro", "skog", "voll",
            "land", "tun", "vag", "gard", "mark", "strand",
    };
    private static final Table NORTHERN_TABLE = new Table(NORTHERN_PREFIXES, NORTHERN_SUFFIXES,
            new String[] {"Ny", "Gamle", "Lille"}, new String[] {"Nord", "Sor", "Ost", "Vest"}, false);

    /** "Wadi Rimal": a place word and a plain word, so every pair reads as a place. */
    static final String[] ARABIC_PREFIXES = {
            "Wadi", "Qasr", "Bir", "Ain", "Dar", "Souk", "Ras", "Tell", "Jebel", "Nahr",
            "Bab", "Hisn", "Khan", "Hamra",
    };
    static final String[] ARABIC_SUFFIXES = {
            "Amal", "Nur", "Zahra", "Hadi", "Salim", "Karim", "Rashid", "Jamil", "Latif", "Hakim",
            "Nasim", "Samir", "Farid", "Basil", "Widad", "Layla", "Amira", "Yasmin", "Safiya", "Huda",
            "Dalia", "Rania", "Sahar", "Munir", "Tariq", "Walid", "Zayd", "Idris", "Khalid", "Majid",
            "Sami", "Fadi", "Anwar", "Qamar", "Najm", "Shams", "Rimal", "Nakhil", "Sahra", "Zaytun",
    };
    private static final Table ARABIC_TABLE = new Table(ARABIC_PREFIXES, ARABIC_SUFFIXES, new String[0], new String[0], true);

    /** "Soko Amani": Swahili place words with West and East African given names and virtue words. */
    static final String[] AFRICAN_PREFIXES = {
            "Mji", "Kijiji", "Mto", "Mlima", "Kilima", "Bonde", "Ziwa", "Pwani", "Msitu", "Boma",
            "Soko", "Kisima", "Nyika", "Kambi", "Mbuga",
    };
    static final String[] AFRICAN_SUFFIXES = {
            "Amani", "Baraka", "Zuri", "Tumaini", "Jabari", "Nuru", "Safari", "Imani", "Kito", "Neema",
            "Subira", "Zawadi", "Furaha", "Upendo", "Mosi", "Ayo", "Kofi", "Ama", "Kwame", "Sade",
            "Tunde", "Chidi", "Ngozi", "Amara", "Zola", "Thabo", "Sipho", "Lerato", "Themba", "Naledi",
            "Bongani", "Zanele", "Kamau", "Wanjiru", "Achieng", "Otieno", "Nia", "Folasade", "Kagiso", "Adaeze",
    };
    private static final Table AFRICAN_TABLE = new Table(AFRICAN_PREFIXES, AFRICAN_SUFFIXES, new String[0], new String[0], true);

    private static Table table(NameStyle style) {
        return switch (style) {
            case CENTRAL -> CENTRAL_TABLE;
            case NORTHERN -> NORTHERN_TABLE;
            case ARABIC -> ARABIC_TABLE;
            case AFRICAN -> AFRICAN_TABLE;
        };
    }

    /** The first-word table of a style, for tests. */
    public static String[] prefixes(NameStyle style) {
        return table(style).prefixes.clone();
    }

    private SettlementNames() {}

    /** The name for {@code id} at try {@code attempt}; the same arguments always give the same name. */
    public static String generate(UUID id, int attempt) {
        return generate(id, attempt, NameStyle.CENTRAL);
    }

    /** As {@link #generate(UUID, int)}, in the place-name style of {@code style}; CENTRAL gives today's names. */
    public static String generate(UUID id, int attempt, NameStyle style) {
        Table table = table(style);
        Random random = new Random(id.getMostSignificantBits() ^ Long.rotateLeft(id.getLeastSignificantBits(), 29)
                ^ attempt * 0x9E3779B97F4A7C15L);
        String base = base(random, table);
        int modifiers = table.spaced.length + table.hyphened.length;
        if (modifiers == 0 || random.nextInt(100) >= MODIFIER_PERCENT) return base;
        int pick = random.nextInt(modifiers);
        return pick < table.spaced.length ? table.spaced[pick] + " " + base : table.hyphened[pick - table.spaced.length] + "-" + base;
    }

    /**
     * The first generated name whose {@link Names#key} is not taken; after {@link #ATTEMPTS} tries, the first try with
     * the lowest free roman numeral from II on.
     */
    public static String unique(UUID id, Predicate<String> keyTaken) {
        return unique(id, NameStyle.CENTRAL, keyTaken);
    }

    /** As {@link #unique(UUID, Predicate)}, in the style of {@code style}. */
    public static String unique(UUID id, NameStyle style, Predicate<String> keyTaken) {
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            String name = generate(id, attempt, style);
            if (!keyTaken.test(Names.key(name))) return name;
        }
        String first = generate(id, 0, style);
        for (int n = 2; n < 40; n++) {
            String name = first + " " + roman(n);
            if (!keyTaken.test(Names.key(name))) return name;
        }
        // 38 settlements with the same name and numerals: practically never; keep trying further attempts.
        for (int attempt = ATTEMPTS; ; attempt++) {
            String name = generate(id, attempt, style) + " " + roman(39);
            if (!keyTaken.test(Names.key(name))) return name;
        }
    }

    /** Prefix + suffix with the joining rules; picks the next suffix when a join would be awkward. */
    private static String base(Random random, Table table) {
        String prefix = table.prefixes[random.nextInt(table.prefixes.length)];
        int s = random.nextInt(table.suffixes.length);
        for (int i = 0; i < table.suffixes.length; i++) {
            String suffix = table.suffixes[(s + i) % table.suffixes.length];
            String joined = table.twoWords ? prefix + " " + suffix : join(prefix, suffix);
            if (joined != null && joined.length() <= BASE_MAX) return joined;
        }
        return table.twoWords ? prefix + " " + table.suffixes[0] : prefix + table.suffixes[0];
    }

    /**
     * Joining rules: a prefix ending in "e" drops it before a vowel ("Heide" + "au" = "Heidau"); the letters on both
     * sides of the join must differ (no "Mühlleben", so never three equal letters either); neither part may contain
     * the other ("Burgburg", "Kirchkirchen"). Null when the pair is refused.
     */
    static String join(String prefix, String suffix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        if (lower.contains(suffix) && suffix.length() >= 3 || suffix.contains(lower)) return null;
        String head = prefix;
        if (lower.endsWith("e") && vowel(suffix.charAt(0))) head = prefix.substring(0, prefix.length() - 1);
        char last = Character.toLowerCase(head.charAt(head.length() - 1));
        if (last == suffix.charAt(0)) return null;
        return head + suffix;
    }

    private static boolean vowel(char c) {
        return "aeiouäöü".indexOf(c) >= 0;
    }

    /** 2 to 39 in roman numerals (I, V and X only). */
    static String roman(int n) {
        StringBuilder out = new StringBuilder();
        out.append("X".repeat(n / 10));
        int r = n % 10;
        out.append(switch (r) {
            case 0 -> "";
            case 4 -> "IV";
            case 9 -> "IX";
            default -> (r >= 5 ? "V" : "") + "I".repeat(r % 5);
        });
        return out.toString();
    }
}
