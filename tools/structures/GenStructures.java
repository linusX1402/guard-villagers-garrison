/*
 * Imports and builds the village buildings of Guard Villagers: Garrison as vanilla structure templates.
 *
 * 15 pieces = 3 types (barracks, guard_tower, armoury) x 5 village styles (plains, desert, savanna, taiga, snowy).
 * Output: src/main/resources/data/guardvillagersgarrison/structure/village/<biome>/<type>.nbt
 *
 * The buildings are built by hand in the test world and saved there with a structure block. This tool turns those saves
 * into the shipped templates. It needs only a plain JDK 25 (no build, no dependencies). Run it from the repository root:
 *
 *     java tools/structures/GenStructures.java --import [DIR]  copy the 15 saves from DIR into tools/structures/hand_built/
 *                                                               (byte for byte), then build the 15 templates. DIR is the
 *                                                               folder that holds <biome>/<type>.nbt; it defaults to
 *                                                               run/saves/Garrison Test Flat/generated/guardvillagersgarrison/structure/village
 *     java tools/structures/GenStructures.java --import [DIR] --only STYLE/TYPE  the same, but copy only that one save,
 *                                                               e.g. desert/barracks
 *     java tools/structures/GenStructures.java                  build the 15 templates from tools/structures/hand_built/ only
 *     java tools/structures/GenStructures.java --validate DIR   build, then check every block id and property name against
 *                                                               the vanilla blockstate jsons in DIR (assets/minecraft/blockstates
 *                                                               extracted from build/moddev/artifacts/minecraft-patched-*-merged.jar)
 *     java tools/structures/GenStructures.java --dump FILE.nbt  print size, palette and special blocks of a template
 *
 * Workflow to change a building: edit it in the test world (structure block, mode Load, name e.g.
 * guardvillagersgarrison:village/plains/guard_tower), save it again, then run --import and commit hand_built/ and the
 * regenerated templates. The loot tables the importer points at come from tools/loot/GenLootTables.java; run that first.
 *
 * What the build does to every hand build (cleanup, then checks; a violated check fails the build of that template):
 * - Entities: only armour stands, item frames, glow item frames, paintings and cushions are kept. Everything else (saved
 *   guards, dropped items) is dropped and printed. The keys UUID, Pos, Motion and Waystones* are removed from kept ones;
 *   vanilla rewrites the position and block_pos when it places the template.
 * - Blocks: the save structure block and the ground layer at y=0 (dirt, grass, sand, ...) are dropped, so the village
 *   terrain stays. KEEP_GROUND lists the exceptions (the desert barracks keep their sand for the processor list). Data markers are kept. Empty Items:[] and components:{} keys are removed.
 * - Containers: chests, trapped chests and barrels lose their items and get a LootTable (see lootTable()). Decorated
 *   pots get the shared pot table and keep their sherds. Shelves and
 *   chiseled bookshelves lose their items (they have no loot table support in 26.4; the mod fills them at worldgen), and
 *   every chiseled bookshelf gets slot_N_occupied=false.
 * - Every entrance jigsaw of the snowy barracks and guard tower gets final_state minecraft:spruce_planks.
 * - Checks: at least 1 jigsaw, all of them entrances (name and target minecraft:building_entrance; with several, world
 *   generation picks one that fits), at least 1 guard spawn marker (data structure
 *   blocks with metadata guardvillagersgarrison:guard_spawn; GuardSpawns turns each into one guard), no entity outside the
 *   allowlist, no container without LootTable or with Items, and every referenced loot table file exists.
 *
 * y=0 is the foundation and floor layer and sits at street level; people walk at y=1 (the snowy barracks floor is at y=2).
 * Since 26.x palette entries are {id, properties}, not the old {Name, Properties}; old keys load as air (the loader below
 * reads both). The procedural builders this tool used to have are in git history (before the import workflow).
 */

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

public class GenStructures {
    /** world_version of Minecraft 26.4.1 (version.json in the Minecraft jar). */
    static final int DATA_VERSION = 5141;
    static final String NS = "guardvillagersgarrison";
    static final String MARKER = NS + ":guard_spawn";
    static final String ENTRANCE = "minecraft:building_entrance";
    static final Path OUT = Path.of("src/main/resources/data/" + NS + "/structure/village");
    static final Path HAND_BUILT = Path.of("tools/structures/hand_built");
    static final Path LOOT_ROOT = Path.of("src/main/resources/data/" + NS + "/loot_table");
    static final Path DEFAULT_IMPORT = Path.of("run/saves/Garrison Test Flat/generated/" + NS + "/structure/village");

    static final List<String> STYLES = List.of("plains", "desert", "savanna", "taiga", "snowy");
    static final List<String> TYPES = List.of("barracks", "guard_tower", "armoury");
    /** Entities that belong to a building. Anything else in a save (guards, dropped items, ...) is dropped. */
    static final Set<String> KEEP_ENTITIES = Set.of("minecraft:armor_stand", "minecraft:item_frame",
            "minecraft:glow_item_frame", "minecraft:painting", "minecraft:cushion");
    static final Set<String> GROUND = Set.of("minecraft:dirt", "minecraft:grass_block", "minecraft:coarse_dirt",
            "minecraft:smooth_stone", "minecraft:podzol", "minecraft:sand", "minecraft:snow_block", "minecraft:red_sand");
    /** Ground blocks a building ships at y=0 although they are in {@link #GROUND}, because its processor list changes them. */
    static final Map<String, Set<String>> KEEP_GROUND = Map.of("desert/barracks", Set.of("minecraft:sand"));
    /** The loot of every decorated pot, whatever the building. */
    static final String POT_TABLE = NS + ":pots/village/decorated_pot";

    public static void main(String[] args) throws IOException {
        Path importDir = null, validateDir = null;
        String only = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--dump" -> {
                    if (i + 1 >= args.length) usage();
                    dump(Path.of(args[i + 1]));
                    return;
                }
                case "--import" -> importDir = i + 1 < args.length && !args[i + 1].startsWith("--") ? Path.of(args[++i]) : DEFAULT_IMPORT;
                case "--only" -> {
                    if (i + 1 >= args.length) usage();
                    only = args[++i];
                }
                case "--validate" -> {
                    if (i + 1 >= args.length) usage();
                    validateDir = Path.of(args[++i]);
                }
                default -> usage();
            }
        }
        if (only != null && importDir == null) usage();
        if (importDir != null) importSaves(importDir, only);
        Set<String> used = new TreeSet<>();
        StringBuilder report = new StringBuilder();
        for (String style : STYLES)
            for (String type : TYPES) build(style, type, used, report);
        System.out.print(report);
        if (validateDir != null) validate(validateDir, used);
    }

    static void usage() {
        System.err.println("usage: java tools/structures/GenStructures.java [--import [DIR] [--only STYLE/TYPE]] [--validate BLOCKSTATES_DIR] | --dump FILE.nbt");
        System.exit(2);
    }

    /**
     * Copies <style>/<type>.nbt of all 15 buildings, or just of {@code only}, from {@code dir} to
     * hand_built/<style>_<type>.nbt, byte for byte.
     */
    static void importSaves(Path dir, String only) throws IOException {
        Files.createDirectories(HAND_BUILT);
        List<String[]> buildings = new ArrayList<>();
        for (String style : STYLES) for (String type : TYPES)
            if (only == null || only.equals(style + "/" + type)) buildings.add(new String[]{style, type});
        if (buildings.isEmpty()) throw new IOException("import: no building named " + only);
        for (String[] b : buildings) {
            Path from = dir.resolve(b[0]).resolve(b[1] + ".nbt");
            if (!Files.exists(from)) throw new IOException("import: missing " + from);
        }
        for (String[] b : buildings) {
            String style = b[0], type = b[1];
            Path from = dir.resolve(style).resolve(type + ".nbt"), to = HAND_BUILT.resolve(style + "_" + type + ".nbt");
            boolean same = Files.exists(to) && Files.mismatch(from, to) == -1;
            Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("import " + from + " -> " + to + (same ? " (unchanged)" : ""));
        }
    }

    // ------------------------------------------------------------------ build one template

    static void build(String style, String type, Set<String> used, StringBuilder report) throws IOException {
        String name = style + "/" + type;
        Path file = HAND_BUILT.resolve(style + "_" + type + ".nbt");
        if (!Files.exists(file))
            throw new IOException(name + ": missing hand build " + file + " (run with --import to copy it from the test world)");
        Grid g = load(file);
        if (g.dataVersion != DATA_VERSION)
            System.out.println("warning: " + file + " has DataVersion " + g.dataVersion + ", expected " + DATA_VERSION);
        Summary s = new Summary();
        cleanBlocks(g, KEEP_GROUND.getOrDefault(name, Set.of()), s);
        cleanEntities(g, s);
        cleanBlockEntities(g, style, type, s);
        checks(g, name, s);
        g.finish();
        write(style, type, g, used, s);
        report.append(s.render(name, g));
    }

    /** What the cleanup did to one building; printed as the import summary. */
    static final class Summary {
        final List<String> droppedEntities = new ArrayList<>();
        final Map<String, Integer> keptEntities = new TreeMap<>();
        final List<String> containers = new ArrayList<>();
        int shelves, bookshelves, structureBlocksDropped;
        final Map<String, Integer> ground = new TreeMap<>();
        final Map<String, Integer> beds = new TreeMap<>();
        final List<String> jigsaws = new ArrayList<>();

        String render(String name, Grid g) {
            StringBuilder sb = new StringBuilder();
            sb.append(name).append("  size ").append(g.sx).append('x').append(g.sy).append('x').append(g.sz).append('\n');
            sb.append("  entities dropped (").append(droppedEntities.size()).append("): ").append(droppedEntities.isEmpty() ? "-" : String.join("; ", droppedEntities)).append('\n');
            sb.append("  entities kept: ").append(keptEntities.isEmpty() ? "-" : keptEntities).append('\n');
            sb.append("  blocks dropped: ").append(ground).append(" ground at y=0, ").append(structureBlocksDropped).append(" save structure blocks\n");
            sb.append("  jigsaws: ").append(jigsaws.isEmpty() ? "none" : String.join("; ", jigsaws)).append('\n');
            for (String c : containers) sb.append("  ").append(c).append('\n');
            sb.append("  shelves ").append(shelves).append(", chiseled bookshelves ").append(bookshelves)
                    .append(", beds ").append(beds.isEmpty() ? "-" : beds).append('\n');
            return sb.toString();
        }
    }

    /** Drops the save structure block and the ground under the build, except the ground blocks in {@code keep}. */
    static void cleanBlocks(Grid g, Set<String> keep, Summary s) {
        for (int x = 0; x < g.sx; x++) for (int y = 0; y < g.sy; y++) for (int z = 0; z < g.sz; z++) {
            String b = g.get(x, y, z);
            if (b == null) continue;
            if (b.startsWith("minecraft:structure_block") && !b.contains("mode=data")) {
                g.set(x, y, z, y == 0 ? null : "air");
                s.structureBlocksDropped++;
            } else if (y == 0 && GROUND.contains(idOf(b)) && !keep.contains(idOf(b))) {
                g.set(x, y, z, null);
                s.ground.merge(idOf(b).substring(10), 1, Integer::sum);
            }
        }
    }

    @SuppressWarnings("unchecked")
    static void cleanEntities(Grid g, Summary s) {
        for (Iterator<Map<String, Object>> it = g.entities.iterator(); it.hasNext(); ) {
            Map<String, Object> e = it.next();
            Map<String, Object> n = (Map<String, Object>) e.get("nbt");
            String id = String.valueOf(n.get("id"));
            if (!KEEP_ENTITIES.contains(id)) {
                s.droppedEntities.add(id + " at " + e.get("blockPos"));
                it.remove();
                continue;
            }
            n.keySet().removeIf(k -> k.equals("UUID") || k.equals("Pos") || k.equals("Motion") || k.startsWith("Waystones"));
            s.keptEntities.merge(id, 1, Integer::sum);
        }
    }

    /** Loot, shelf and bookshelf cleanup of the block entity data, plus the entrance jigsaw's final state. */
    static void cleanBlockEntities(Grid g, String style, String type, Summary s) {
        int jigsawY = Integer.MAX_VALUE; // the lowest entrance
        for (int x = 0; x < g.sx; x++) for (int y = 0; y < g.sy; y++) for (int z = 0; z < g.sz; z++)
            if (g.get(x, y, z) != null && idOf(g.get(x, y, z)).equals("minecraft:jigsaw")) jigsawY = Math.min(jigsawY, y);
        if (jigsawY == Integer.MAX_VALUE) throw new IllegalStateException(style + "/" + type + ": has no entrance jigsaw");
        for (int x = 0; x < g.sx; x++) for (int y = 0; y < g.sy; y++) for (int z = 0; z < g.sz; z++) {
            String b = g.get(x, y, z);
            if (b == null) continue;
            String id = idOf(b), key = key(x, y, z);
            Map<String, Object> nbt = g.nbt.get(key);
            if (nbt != null) {
                if (nbt.get("components") instanceof Map<?, ?> c && c.isEmpty()) nbt.remove("components");
                if (nbt.get("Items") instanceof List<?> l && l.isEmpty()) nbt.remove("Items");
            }
            switch (id) {
                case "minecraft:chest", "minecraft:trapped_chest", "minecraft:barrel" -> {
                    String table = lootTable(style, type, id, y, jigsawY);
                    requireTable(style, type, table);
                    Map<String, Object> t = new LinkedHashMap<>();
                    t.put("id", id);
                    t.put("LootTable", table);
                    g.nbt.put(key, t);
                    s.containers.add(id.substring(10) + " " + x + "," + y + "," + z + " -> " + table);
                }
                case "minecraft:decorated_pot" -> {
                    requireTable(style, type, POT_TABLE);
                    Map<String, Object> t = nbt == null ? new LinkedHashMap<>() : nbt; // keeps the sherds
                    t.remove("item");
                    t.put("id", id);
                    t.put("LootTable", POT_TABLE);
                    g.nbt.put(key, t);
                    s.containers.add(id.substring(10) + " " + x + "," + y + "," + z + " -> " + POT_TABLE);
                }
                case "minecraft:chiseled_bookshelf" -> {
                    if (nbt != null) nbt.remove("Items");
                    g.blocks[x][y][z] = b.replaceAll("slot_(\\d)_occupied=true", "slot_$1_occupied=false");
                    s.bookshelves++;
                }
                case "minecraft:jigsaw" -> {
                    String finalState = style.equals("snowy") && !type.equals("armoury") ? "minecraft:spruce_planks" : null;
                    if (nbt != null && finalState != null) nbt.put("final_state", finalState);
                    s.jigsaws.add(x + "," + y + "," + z + " " + b.substring(id.length()) + " final_state=" + (nbt == null ? "?" : nbt.get("final_state")));
                }
                case "minecraft:structure_block" -> { if (nbt != null && "Dev".equals(nbt.get("author"))) nbt.put("author", ""); }
                default -> {
                    if (id.endsWith("_shelf")) {
                        if (nbt != null) nbt.remove("Items");
                        s.shelves++;
                    }
                    if (id.endsWith("_bed")) s.beds.merge(id.substring(10), 1, Integer::sum);
                }
            }
        }
    }

    static void requireTable(String style, String type, String table) {
        if (!Files.exists(LOOT_ROOT.resolve(table.substring(NS.length() + 1) + ".json")))
            throw new IllegalStateException(style + "/" + type + ": loot table " + table + " has no file under " + LOOT_ROOT
                    + " (run tools/loot/GenLootTables.java)");
    }

    /**
     * The loot table of a container, by rule (the coordinates of the old saves do not matter):
     * chest and trapped chest: chests/village/&lt;style&gt;/&lt;type&gt;; barrel in a barracks: barracks_loft on the upper floor
     * (y at least the lowest jigsaw's y + 3, the loft), else barracks; barrel in a tower or armoury: that building's barrel table.
     */
    static String lootTable(String style, String type, String block, int y, int jigsawY) {
        String path;
        if (!block.equals("minecraft:barrel")) path = "chests/village/" + style + "/" + type;
        else if (type.equals("barracks")) path = "barrels/village/" + style + "/" + (y >= jigsawY + 3 ? "barracks_loft" : "barracks");
        else path = "barrels/village/" + style + "/" + type;
        return NS + ":" + path;
    }

    // ------------------------------------------------------------------ checks

    @SuppressWarnings("unchecked")
    static void checks(Grid g, String name, Summary s) {
        List<String> problems = new ArrayList<>();
        int jigsaws = 0, markers = 0;
        for (int x = 0; x < g.sx; x++) for (int y = 0; y < g.sy; y++) for (int z = 0; z < g.sz; z++) {
            String b = g.get(x, y, z);
            if (b == null) continue;
            String id = idOf(b);
            Map<String, Object> nbt = g.nbt.get(key(x, y, z));
            String at = id + " at " + x + "," + y + "," + z;
            if (id.equals("minecraft:jigsaw")) {
                jigsaws++;
                if (nbt == null || !ENTRANCE.equals(nbt.get("name")) || !ENTRANCE.equals(nbt.get("target")))
                    problems.add("jigsaw is not an entrance (name/target " + ENTRANCE + "): " + at);
            }
            if (nbt != null && MARKER.equals(nbt.get("metadata"))) markers++;
            if (id.equals("minecraft:chest") || id.equals("minecraft:trapped_chest") || id.equals("minecraft:barrel")
                    || id.equals("minecraft:decorated_pot")) {
                if (nbt == null || !(nbt.get("LootTable") instanceof String)) problems.add("container without LootTable: " + at);
                else if (nbt.containsKey("Items")) problems.add("container with Items: " + at);
            }
        }
        if (jigsaws < 1) problems.add("has no entrance jigsaw, needs at least 1");
        if (markers < 1) problems.add("has no guard spawn marker, needs at least 1");
        for (Map<String, Object> e : g.entities) {
            String id = String.valueOf(((Map<String, Object>) e.get("nbt")).get("id"));
            if (!KEEP_ENTITIES.contains(id)) problems.add("entity outside the allowlist: " + id);
        }
        if (!problems.isEmpty()) throw new IllegalStateException(name + ": " + String.join("; ", problems));
    }

    static String key(int x, int y, int z) { return x + "," + y + "," + z; }

    // ------------------------------------------------------------------ grid

    static final class Grid {
        final int sx, sy, sz;
        int dataVersion;
        final String[][][] blocks;
        final Map<String, Map<String, Object>> nbt = new HashMap<>();
        final List<Map<String, Object>> entities = new ArrayList<>();

        Grid(int sx, int sy, int sz) {
            this.sx = sx; this.sy = sy; this.sz = sz;
            blocks = new String[sx][sy][sz];
        }

        void set(int x, int y, int z, String state) {
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz)
                throw new IllegalArgumentException("outside " + sx + "x" + sy + "x" + sz + ": " + x + "," + y + "," + z + " " + state);
            blocks[x][y][z] = state == null ? null : mc(state);
            nbt.remove(key(x, y, z));
        }

        String get(int x, int y, int z) {
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) return null;
            return blocks[x][y][z];
        }

        /** Air everywhere else above the foundation layer; cells left null at y=0 stay structure void. */
        void finish() {
            for (int x = 0; x < sx; x++) for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++)
                if (blocks[x][y][z] == null && y > 0) blocks[x][y][z] = "minecraft:air";
        }
    }

    static String mc(String id) { return id.contains(":") ? id : "minecraft:" + id; }

    static String idOf(String state) {
        int i = state.indexOf('[');
        return i < 0 ? state : state.substring(0, i);
    }

    /** Blocks that hang on or sit beside others; written after the full blocks, like vanilla. */
    static final List<String> NOT_FULL = List.of("air", "stairs", "slab", "door", "torch", "lantern", "pane", "fence",
            "_wall", "ladder", "anvil", "grindstone", "lectern", "chest", "garrison_board", "jigsaw", "structure_block",
            "dirt_path", "pressure_plate", "carpet", "_bed", "banner", "structure_void", "cobweb", "candle", "snow[",
            "minecraft:snow", "campfire", "icicle", "button", "_sign", "vine", "trapdoor", "flower_pot");

    static boolean isFullBlock(String id) {
        if (id.equals("minecraft:snow_block")) return true;
        for (String s : NOT_FULL) if (id.contains(s)) return false;
        return true;
    }

    // ------------------------------------------------------------------ nbt in and out

    @SuppressWarnings("unchecked")
    static Grid load(Path file) throws IOException {
        Map<String, Object> root;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            in.readByte();
            in.readUTF();
            root = (Map<String, Object>) read(in, 10);
        }
        List<Object> size = (List<Object>) root.get("size");
        Grid g = new Grid((Integer) size.get(0), (Integer) size.get(1), (Integer) size.get(2));
        g.dataVersion = (Integer) root.getOrDefault("DataVersion", 0);
        List<String> palette = new ArrayList<>();
        for (Object o : (List<Object>) root.get("palette")) {
            Map<String, Object> e = (Map<String, Object>) o;
            String id = (String) (e.containsKey("id") ? e.get("id") : e.get("Name"));
            Map<String, Object> props = (Map<String, Object>) (e.containsKey("properties") ? e.get("properties") : e.get("Properties"));
            StringBuilder sb = new StringBuilder(id);
            if (props != null && !props.isEmpty()) {
                sb.append('[');
                new TreeMap<>(props).forEach((k, v) -> sb.append(k).append('=').append(v).append(','));
                sb.setCharAt(sb.length() - 1, ']');
            }
            palette.add(sb.toString());
        }
        for (Object o : (List<Object>) root.get("blocks")) {
            Map<String, Object> b = (Map<String, Object>) o;
            List<Object> pos = (List<Object>) b.get("pos");
            int x = (Integer) pos.get(0), y = (Integer) pos.get(1), z = (Integer) pos.get(2);
            g.set(x, y, z, palette.get((Integer) b.get("state")));
            if (b.get("nbt") instanceof Map<?, ?> n) g.nbt.put(key(x, y, z), (Map<String, Object>) n);
        }
        for (Object o : (List<Object>) root.getOrDefault("entities", List.of())) g.entities.add((Map<String, Object>) o);
        return g;
    }

    static void write(String style, String type, Grid g, Set<String> used, Summary s) throws IOException {
        List<String> palette = new ArrayList<>();
        Map<String, Integer> index = new HashMap<>();
        List<Map<String, Object>> solid = new ArrayList<>(), rest = new ArrayList<>();
        for (int y = 0; y < g.sy; y++) for (int z = 0; z < g.sz; z++) for (int x = 0; x < g.sx; x++) {
            String state = g.blocks[x][y][z];
            if (state == null) continue; // left out = structure void: keeps the ground around the foundation
            int id = index.computeIfAbsent(state, k -> { palette.add(k); return palette.size() - 1; });
            used.add(state);
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("pos", List.of(x, y, z));
            b.put("state", id);
            Map<String, Object> extra = g.nbt.get(key(x, y, z));
            if (extra != null) b.put("nbt", extra);
            // like vanilla: full blocks first, then blocks that hang on others
            (isFullBlock(idOf(state)) ? solid : rest).add(b);
        }
        List<Object> blocks = new ArrayList<>(solid);
        blocks.addAll(rest);
        List<Object> pal = new ArrayList<>();
        for (String state : palette) pal.add(paletteEntry(state));

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("size", List.of(g.sx, g.sy, g.sz));
        root.put("entities", new ArrayList<>(g.entities));
        root.put("blocks", blocks);
        root.put("palette", pal);
        root.put("DataVersion", DATA_VERSION);

        Path file = OUT.resolve(style).resolve(type + ".nbt");
        Files.createDirectories(file.getParent());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file))))) {
            out.writeByte(10);
            out.writeUTF("");
            writePayload(out, root);
        }
        System.out.println("wrote " + file + " (" + g.sx + "x" + g.sy + "x" + g.sz + ", " + pal.size() + " states, "
                + blocks.size() + " blocks, " + g.entities.size() + " entities)");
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

    static int tagType(Object o) {
        if (o instanceof Byte) return 1;
        if (o instanceof Short) return 2;
        if (o instanceof Integer) return 3;
        if (o instanceof Long) return 4;
        if (o instanceof Float) return 5;
        if (o instanceof Double) return 6;
        if (o instanceof byte[]) return 7;
        if (o instanceof String) return 8;
        if (o instanceof List) return 9;
        if (o instanceof Map) return 10;
        if (o instanceof int[]) return 11;
        if (o instanceof long[]) return 12;
        throw new IllegalArgumentException(String.valueOf(o));
    }

    @SuppressWarnings("unchecked")
    static void writePayload(DataOutputStream out, Object o) throws IOException {
        switch (o) {
            case Byte b -> out.writeByte(b);
            case Short s -> out.writeShort(s);
            case Integer i -> out.writeInt(i);
            case Long l -> out.writeLong(l);
            case Float f -> out.writeFloat(f);
            case Double d -> out.writeDouble(d);
            case byte[] a -> { out.writeInt(a.length); out.write(a); }
            case String s -> out.writeUTF(s);
            case int[] a -> { out.writeInt(a.length); for (int v : a) out.writeInt(v); }
            case long[] a -> { out.writeInt(a.length); for (long v : a) out.writeLong(v); }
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

    // ------------------------------------------------------------------ checks

    static final Set<String> NON_VISUAL = Set.of("waterlogged", "powered", "occupied", "signal_fire");

    static void validate(Path blockstates, Set<String> used) throws IOException {
        int problems = 0;
        for (String state : used) {
            String id = idOf(state);
            if (!id.startsWith("minecraft:")) continue;
            Path json = blockstates.resolve(id.substring("minecraft:".length()) + ".json");
            if (!Files.exists(json)) { System.out.println("UNKNOWN BLOCK " + id); problems++; continue; }
            String text = Files.readString(json);
            // Blocks drawn by a block entity renderer (chests, beds) list no properties in their blockstate file.
            if (!text.contains("=") && !text.contains("\"when\"")) continue;
            if (paletteEntry(state).get("properties") instanceof Map<?, ?> props)
                for (Map.Entry<?, ?> p : props.entrySet()) {
                    String k = (String) p.getKey();
                    if (NON_VISUAL.contains(k)) continue;
                    if (!(text.contains(k + "=") || text.contains("\"" + k + "\""))) {
                        System.out.println("UNKNOWN PROPERTY " + k + " on " + state); problems++;
                    }
                }
        }
        System.out.println("validated " + used.size() + " states, " + problems + " problems");
    }

    @SuppressWarnings("unchecked")
    static void dump(Path file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
            in.readByte();
            in.readUTF();
            Map<String, Object> root = (Map<String, Object>) read(in, 10);
            List<Object> palette = (List<Object>) root.get("palette");
            List<Object> blocks = (List<Object>) root.get("blocks");
            System.out.println(file + ": DataVersion " + root.get("DataVersion") + ", size " + root.get("size")
                    + ", " + palette.size() + " states, " + blocks.size() + " blocks, " + ((List<?>) root.get("entities")).size() + " entities");
            Map<Object, Integer> counts = new HashMap<>();
            for (Object o : blocks) counts.merge(((Map<String, Object>) o).get("state"), 1, Integer::sum);
            for (int i = 0; i < palette.size(); i++) System.out.println("  " + counts.get(i) + "x " + palette.get(i));
            for (Object o : blocks) {
                Map<String, Object> b = (Map<String, Object>) o;
                if (b.containsKey("nbt")) System.out.println("  " + b.get("pos") + " " + palette.get((Integer) b.get("state")) + " " + b.get("nbt"));
            }
            for (Object e : (List<Object>) root.get("entities")) System.out.println("  entity " + e);
        }
    }

    static Object read(DataInputStream in, int t) throws IOException {
        return switch (t) {
            case 1 -> in.readByte();
            case 2 -> in.readShort();
            case 3 -> in.readInt();
            case 4 -> in.readLong();
            case 5 -> in.readFloat();
            case 6 -> in.readDouble();
            case 7 -> { byte[] b = new byte[in.readInt()]; in.readFully(b); yield b; }
            case 8 -> in.readUTF();
            case 9 -> {
                int et = in.readByte(), n = in.readInt();
                List<Object> l = new ArrayList<>();
                for (int i = 0; i < n; i++) l.add(read(in, et));
                yield l;
            }
            case 10 -> {
                Map<String, Object> m = new LinkedHashMap<>();
                for (int ct; (ct = in.readByte()) != 0; ) { String k = in.readUTF(); m.put(k, read(in, ct)); }
                yield m;
            }
            case 11 -> { int[] r = new int[in.readInt()]; for (int i = 0; i < r.length; i++) r[i] = in.readInt(); yield r; }
            case 12 -> { long[] r = new long[in.readInt()]; for (int i = 0; i < r.length; i++) r[i] = in.readLong(); yield r; }
            default -> throw new IOException("bad tag " + t);
        };
    }
}
