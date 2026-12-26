import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Generates the garrison street templates: short straight village streets whose side jigsaws only offer the garrison
 * pool ({@code guardvillagersgarrison:village/<style>/garrison}), so a garrison building can only appear next to one.
 *
 * <p>Run from the repository root (JDK 25, single-file source launch):
 * <pre>
 *     java tools/structures/GenStreets.java                      write and validate the templates
 *     java tools/structures/GenStreets.java --validate DIR       also check every block id against the vanilla blockstate
 *                                                                jsons in DIR (assets/minecraft/blockstates)
 * </pre>
 * Writing is idempotent: gzip carries no timestamp, and a file whose bytes would not change is left alone.
 *
 * <p>Self-contained on purpose: it has its own NBT writer and checks, and shares nothing with {@code GenStructures}.
 *
 * <p>Layout (x is across the street, z along it; every street is generated from scratch, no vanilla file is copied):
 * <pre>
 *     x 0..2      the path, 3 wide, one layer at y0; the street jigsaws sit in the middle (x1, y1) at both ends
 *     x 3..15     empty lot at y0 (air, like vanilla), reserved for the building
 *     x 2, y1     N adjacent building_entrance jigsaws facing east, offering the garrison pool
 * </pre>
 * Why the box is this big: when a jigsaw targets a block inside its own piece's bounding box, vanilla only accepts a
 * child that fits inside that box (see {@code Placer.tryPlacingChildren}, {@code attachInsideSource}). The buildings are
 * at most 12 deep and 13 wide with their entrance 5 or 7 blocks from one end of the wide side, so a lot of 13 deep and
 * the entrances at z 7 and up (both ends of the street at least 7 and 5 away) fit every garrison building, whichever
 * way round it is placed. The desert barracks are the exception with 8 blocks beside an entrance, but they have two
 * entrances with the long side in opposite directions, so one of them fits at every street entrance. The height is grown by vanilla itself (expansion hack) up to the tallest child pool.
 */
public class GenStreets {
    static final Path OUT = Path.of("src/main/resources/data/guardvillagersgarrison/structure/village");
    static final int DATA_VERSION = 5141;
    static final String MOD = "guardvillagersgarrison";

    /** Village style and the block its vanilla straight streets are made of. */
    record Style(String name, String path) {}

    static final List<Style> STYLES = List.of(
            new Style("plains", "minecraft:dirt_path"),
            new Style("desert", "minecraft:smooth_sandstone"),
            new Style("savanna", "minecraft:dirt_path"),
            new Style("taiga", "minecraft:dirt_path"),
            new Style("snowy", "minecraft:dirt_path"));

    /** A street variant: length along z, and the z of the adjacent entrance jigsaws. */
    record Variant(String name, int length, int firstEntrance, int entrances) {}

    static final int WIDTH = 16;
    static final int HEIGHT = 2;
    static final List<Variant> VARIANTS = List.of(
            new Variant("garrison_straight_01", 19, 7, 5),
            new Variant("garrison_straight_02", 17, 7, 3));

    public static void main(String[] args) throws IOException {
        Path blockstates = args.length == 2 && args[0].equals("--validate") ? Path.of(args[1]) : null;
        if (args.length != 0 && blockstates == null) {
            System.err.println("usage: java tools/structures/GenStreets.java [--validate <blockstates dir>]");
            System.exit(2);
        }
        Set<String> used = new TreeSet<>();
        int problems = 0;
        for (Style style : STYLES)
            for (Variant variant : VARIANTS) {
                Path file = OUT.resolve(style.name()).resolve("streets").resolve(variant.name() + ".nbt");
                write(file, build(style, variant));
                problems += check(file, style, variant, used);
            }
        if (blockstates != null) problems += validateBlocks(blockstates, used);
        if (problems > 0) {
            System.out.println(problems + " problems");
            System.exit(1);
        }
        System.out.println("ok: " + STYLES.size() * VARIANTS.size() + " street templates");
    }

    // ------------------------------------------------------------------ building

    static Map<String, Object> build(Style style, Variant v) {
        List<String> palette = List.of(style.path(), "minecraft:air", "minecraft:jigsaw[orientation=north_up]",
                "minecraft:jigsaw[orientation=south_up]", "minecraft:jigsaw[orientation=east_up]");
        List<Object> blocks = new ArrayList<>();
        for (int x = 0; x < WIDTH; x++)
            for (int z = 0; z < v.length(); z++) blocks.add(block(x, 0, z, x < 3 ? 0 : 1, null));
        String streets = "minecraft:village/" + style.name() + "/streets";
        String garrison = MOD + ":village/" + style.name() + "/garrison";
        blocks.add(block(1, 1, 0, 2, jigsaw("minecraft:street", streets)));
        blocks.add(block(1, 1, v.length() - 1, 3, jigsaw("minecraft:street", streets)));
        for (int i = 0; i < v.entrances(); i++)
            blocks.add(block(2, 1, v.firstEntrance() + i, 4, jigsaw("minecraft:building_entrance", garrison)));

        List<Object> pal = new ArrayList<>();
        for (String state : palette) pal.add(paletteEntry(state));
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("size", List.of(WIDTH, HEIGHT, v.length()));
        root.put("entities", new ArrayList<>());
        root.put("blocks", blocks);
        root.put("palette", pal);
        root.put("DataVersion", DATA_VERSION);
        return root;
    }

    static Map<String, Object> block(int x, int y, int z, int state, Map<String, Object> nbt) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("pos", List.of(x, y, z));
        b.put("state", state);
        if (nbt != null) b.put("nbt", nbt);
        return b;
    }

    /** Same fields as the vanilla street jigsaws; the target equals the name, so streets and houses match as in vanilla. */
    static Map<String, Object> jigsaw(String name, String pool) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("joint", "aligned");
        t.put("final_state", "minecraft:structure_void");
        t.put("name", name);
        t.put("pool", pool);
        t.put("id", "minecraft:jigsaw");
        t.put("target", name);
        return t;
    }

    static Map<String, Object> paletteEntry(String state) {
        Map<String, Object> e = new LinkedHashMap<>();
        int i = state.indexOf('[');
        e.put("id", i < 0 ? state : state.substring(0, i));
        if (i >= 0) {
            Map<String, Object> props = new TreeMap<>();
            for (String kv : state.substring(i + 1, state.length() - 1).split(",")) {
                String[] p = kv.split("=");
                props.put(p[0], p[1]);
            }
            e.put("properties", props);
        }
        return e;
    }

    // ------------------------------------------------------------------ writing

    static void write(Path file, Map<String, Object> root) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            writePayload(out, root);
        }
        byte[] data = bytes.toByteArray();
        if (Files.exists(file) && Arrays.equals(Files.readAllBytes(file), data)) {
            System.out.println("unchanged " + file);
            return;
        }
        Files.createDirectories(file.getParent());
        Files.write(file, data);
        System.out.println("wrote " + file);
    }

    static int tagType(Object o) {
        if (o instanceof Byte) return 1;
        if (o instanceof Integer) return 3;
        if (o instanceof String) return 8;
        if (o instanceof List) return 9;
        if (o instanceof Map) return 10;
        throw new IllegalArgumentException(String.valueOf(o));
    }

    @SuppressWarnings("unchecked")
    static void writePayload(DataOutputStream out, Object o) throws IOException {
        switch (o) {
            case Byte b -> out.writeByte(b);
            case Integer i -> out.writeInt(i);
            case String s -> out.writeUTF(s);
            case List<?> l -> {
                out.writeByte(l.isEmpty() ? 0 : tagType(l.get(0)));
                out.writeInt(l.size());
                for (Object e : l) writePayload(out, e);
            }
            case Map<?, ?> m -> {
                for (Map.Entry<String, Object> e : ((Map<String, Object>) m).entrySet()) {
                    out.writeByte(tagType(e.getValue()));
                    out.writeUTF(e.getKey());
                    writePayload(out, e.getValue());
                }
                out.writeByte(0);
            }
            default -> throw new IllegalArgumentException(String.valueOf(o));
        }
    }

    // ------------------------------------------------------------------ reading and checks

    static Object read(DataInputStream in, int t) throws IOException {
        return switch (t) {
            case 1 -> in.readByte();
            case 2 -> in.readShort();
            case 3 -> in.readInt();
            case 4 -> in.readLong();
            case 5 -> in.readFloat();
            case 6 -> in.readDouble();
            case 8 -> in.readUTF();
            case 9 -> {
                int et = in.readByte(), n = in.readInt();
                List<Object> l = new ArrayList<>();
                for (int i = 0; i < n; i++) l.add(read(in, et));
                yield l;
            }
            case 10 -> {
                Map<String, Object> m = new LinkedHashMap<>();
                for (int ct; (ct = in.readByte()) != 0; ) {
                    String k = in.readUTF();
                    m.put(k, read(in, ct));
                }
                yield m;
            }
            default -> throw new IOException("unexpected tag type " + t);
        };
    }

    /** Reads the file back from disk and checks it against what the design says it must contain. Returns the problem count. */
    @SuppressWarnings("unchecked")
    static int check(Path file, Style style, Variant v, Set<String> used) throws IOException {
        Map<String, Object> root;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            in.readByte();
            in.readUTF();
            root = (Map<String, Object>) read(in, 10);
        }
        int problems = 0;
        String name = style.name() + "/" + v.name();
        if (!Integer.valueOf(DATA_VERSION).equals(root.get("DataVersion"))) problems += fail(name, "DataVersion " + root.get("DataVersion"));
        if (!List.of(WIDTH, HEIGHT, v.length()).equals(root.get("size"))) problems += fail(name, "size " + root.get("size"));

        List<Map<String, Object>> palette = (List<Map<String, Object>>) root.get("palette");
        List<String> states = new ArrayList<>();
        for (Map<String, Object> e : palette) {
            if (!e.containsKey("id")) problems += fail(name, "palette entry without id (old Name format?): " + e);
            String id = (String) e.get("id");
            states.add(id + (e.containsKey("properties") ? e.get("properties").toString() : ""));
            used.add(id);
        }

        int jigsaws = 0, streetJigsaws = 0, entranceJigsaws = 0, path = 0;
        String streets = "minecraft:village/" + style.name() + "/streets";
        String garrison = MOD + ":village/" + style.name() + "/garrison";
        for (Map<String, Object> b : (List<Map<String, Object>>) root.get("blocks")) {
            List<Integer> pos = (List<Integer>) b.get("pos");
            String id = (String) palette.get((Integer) b.get("state")).get("id");
            if (id.equals(style.path())) path++;
            if (!id.equals("minecraft:jigsaw")) continue;
            jigsaws++;
            Map<String, Object> nbt = (Map<String, Object>) b.get("nbt");
            Map<String, Object> props = (Map<String, Object>) palette.get((Integer) b.get("state")).get("properties");
            String orientation = props == null ? null : (String) props.get("orientation");
            if (nbt == null) { problems += fail(name, "jigsaw without nbt at " + pos); continue; }
            String where = pos.toString();
            if (!"aligned".equals(nbt.get("joint"))) problems += fail(name, "joint at " + where);
            if (!"minecraft:structure_void".equals(nbt.get("final_state"))) problems += fail(name, "final_state at " + where);
            if (!"minecraft:jigsaw".equals(nbt.get("id"))) problems += fail(name, "id at " + where);
            if (pos.get(1) != 1) problems += fail(name, "jigsaw not at y1: " + where);
            if (!Objects.equals(nbt.get("name"), nbt.get("target"))) problems += fail(name, "name != target at " + where);
            if ("minecraft:street".equals(nbt.get("name"))) {
                streetJigsaws++;
                boolean north = pos.equals(List.of(1, 1, 0)) && "north_up".equals(orientation);
                boolean south = pos.equals(List.of(1, 1, v.length() - 1)) && "south_up".equals(orientation);
                if (!north && !south) problems += fail(name, "street jigsaw at " + where + " facing " + orientation);
                if (!streets.equals(nbt.get("pool"))) problems += fail(name, "street pool at " + where + ": " + nbt.get("pool"));
            } else if ("minecraft:building_entrance".equals(nbt.get("name"))) {
                entranceJigsaws++;
                int z = pos.get(2);
                if (pos.get(0) != 2 || z < v.firstEntrance() || z >= v.firstEntrance() + v.entrances() || !"east_up".equals(orientation))
                    problems += fail(name, "entrance jigsaw at " + where + " facing " + orientation);
                if (!garrison.equals(nbt.get("pool"))) problems += fail(name, "entrance pool at " + where + ": " + nbt.get("pool"));
            } else {
                problems += fail(name, "unknown jigsaw name " + nbt.get("name") + " at " + where);
            }
        }
        if (streetJigsaws != 2) problems += fail(name, streetJigsaws + " street jigsaws, needs 2");
        if (entranceJigsaws != v.entrances() || entranceJigsaws < 3 || entranceJigsaws > 5)
            problems += fail(name, entranceJigsaws + " entrance jigsaws, needs " + v.entrances() + " (3 to 5)");
        if (jigsaws != 2 + v.entrances()) problems += fail(name, jigsaws + " jigsaws in total");
        if (path != 3 * v.length()) problems += fail(name, path + " path blocks, needs " + 3 * v.length());
        // the lot must hold the biggest garrison building (13 wide, entrance 5 or 7 from one end)
        if (v.firstEntrance() < 7 || v.firstEntrance() + v.entrances() - 1 > v.length() - 1 - 7)
            problems += fail(name, "entrances too close to the ends for a 13 wide building");
        return problems;
    }

    static int fail(String name, String message) {
        System.out.println("PROBLEM " + name + ": " + message);
        return 1;
    }

    static int validateBlocks(Path blockstates, Set<String> used) throws IOException {
        int problems = 0;
        for (String id : used) {
            if (!id.startsWith("minecraft:")) continue;
            if (!Files.exists(blockstates.resolve(id.substring("minecraft:".length()) + ".json"))) {
                System.out.println("UNKNOWN BLOCK " + id);
                problems++;
            }
        }
        System.out.println("validated " + used.size() + " block ids, " + problems + " problems");
        return problems;
    }
}
