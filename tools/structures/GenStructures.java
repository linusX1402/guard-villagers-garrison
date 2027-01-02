/*
 * Imports and builds the village buildings of Guard Villagers: Garrison as vanilla structure templates.
 *
 * 18 pieces: barracks, guard_tower and armoury for each of the 5 village styles (plains, desert, savanna, taiga, snowy),
 *  the plains stable and the desert armoury cellar. The plains has two guard towers, plains/guard_tower_1 and
 * plains/guard_tower_2 (a building with several variants gets a _<number> suffix; the rules use the type without it). Only the buildings in BUILDINGS exist; the other styles have no stable.
 * Output: src/main/resources/data/guardvillagersgarrison/structure/village/<biome>/<type>.nbt
 *
 * plains/guard_tower.nbt, snowy/barracks.nbt, savanna/barracks.nbt, savanna/guard_tower.nbt, taiga/barracks.nbt and taiga/armoury.nbt (without suffix) are NOT built here any more. They are the legacy templates of version 0.1.0, shipped
 * unchanged, in no template pool, so villages saved by 0.1.0 and guard replacement in old worlds still find them.
 *
 * The buildings are built by hand in the test world and saved there with a structure block. This tool turns those saves
 * into the shipped templates. It needs only a plain JDK 25 (no build, no dependencies). Run it from the repository root:
 *
 *     java tools/structures/GenStructures.java --import [DIR]  copy the listed saves from DIR into tools/structures/hand_built/
 *                                                               (byte for byte), then build the templates. DIR is the
 *                                                               folder that holds <biome>/<type>.nbt; it defaults to
 *                                                               run/saves/Garrison Test Flat/generated/guardvillagersgarrison/structure/village
 *     java tools/structures/GenStructures.java --import [DIR] --only STYLE/TYPE  the same, but copy only that one save,
 *                                                               e.g. desert/barracks
 *     java tools/structures/GenStructures.java                  build the templates from tools/structures/hand_built/ only
 *     java tools/structures/GenStructures.java --validate DIR   build, then check every block id and property name against
 *                                                               the vanilla blockstate jsons in DIR (assets/minecraft/blockstates
 *                                                               extracted from build/moddev/artifacts/minecraft-patched-*-merged.jar)
 *     java tools/structures/GenStructures.java --selftest        run the cleanup and check rules on small in-memory grids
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
 *   terrain stays. Air at y=0 is dropped too in DROP_GROUND_AIR. KEEP_GROUND lists the exceptions (the desert barracks keep their sand for the processor list). Data markers are kept. Empty Items:[] and components:{} keys are removed.
 * - Containers: chests, trapped chests and barrels lose their items and get a LootTable (see lootTable()). Decorated
 *   pots get the shared pot table and keep their sherds. Shelves and
 *   chiseled bookshelves lose their items (they have no loot table support in 26.4; the mod fills them at worldgen), and
 *   every chiseled bookshelf gets slot_N_occupied=false.
 * - Every entrance jigsaw of the snowy barracks and guard tower gets final_state minecraft:spruce_planks.
 * - The taiga barracks entrance jigsaw gets final_state minecraft:spruce_stairs[facing=east,half=bottom].
 * - Jigsaws into a villagers pool become their final_state: the mod spawns the armoury's villagers itself.
 * - The cellar (desert/armoury_cellar, an optional jigsaw child of the desert armoury): its connector becomes up_east to
 *   match the armoury's down_east. It needs no entrance and no guard marker.
 * - Checks: at least 1 jigsaw, all of them entrances or a cellar connector or a cat spawn (name and target minecraft:building_entrance; with several, world
 *   generation picks one that fits), at least 1 guard spawn marker (data structure
 *   blocks with metadata guardvillagersgarrison:guard_spawn; GuardSpawns turns each into one guard), no entity outside the
 *   allowlist, no container without LootTable or with Items, and every referenced loot table file exists.
 *
 * The plains armoury marks its entrance side: grass and dirt in MARKED_GROUND (x 0-2, z 1-9 at y=0, the strip in front of the
 * west entrances) are not dropped but become minecraft:lime_wool, which armoury_plains.json turns into dirt_path (30%) or
 * grass_block. All other ground is dropped as everywhere. Row z=0 is never shipped, because the street runs there when a
 * north entrance connects; andesite is not in GROUND and stays (the processor list turns 40% into gravel).
 *
 * The plains barracks keeps minecraft:green_wool (18 blocks at y=0, the porch floor); it is not in GROUND. barracks_plains.json turns
 * it into cobblestone (40%), dirt_path (40%) or grass_block (20%), so no wool is left in the world.
 * The savanna armoury ships its coarse_dirt (KEEP_GROUND): armoury_savanna.json leaves out 10% of it, so the terrain shows.
 *
 * The stables differ: only grass_block is dropped at y=0 (their floor is real: coarse_dirt, smooth_stone, sand); besides
 * the one entrance jigsaw they have spawn jigsaws (minecraft:bottom, facing up, non-empty final_state, pool in SPAWN_POOLS
 * or the villager pool of their style; counts are printed) and at most 2 guard markers; they are at most 17 wide with at
 * most 9 blocks each side of the entrance, and at most 14 deep counted from the entrance layer to the back. The desert
 * stable's front chest has its own loot table (CHEST_TABLES). The loot tables come from tools/loot/GenLootTables.java; a
 * missing one is only a warning.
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

    static final String CELLAR = "armoury_cellar", CELLAR_CONNECTOR = NS + ":cellar", CATS = "minecraft:village/common/cats";
    /** Styles whose armoury has a cellar template (an optional jigsaw child, see template_pool/village/STYLE/armoury_cellar). */
    static final List<String> CELLAR_STYLES = List.of("desert");

    /** variant is "" or "_<number>" (a building with several templates, e.g. plains/guard_tower_1); rules use the type only. */
    record Building(String style, String type, String variant) {
        Building(String style, String type) { this(style, type, ""); }
        String name() { return style + "/" + type + variant; }
        String file() { return type + variant; }
    }

    /** Every building that exists. --import copies only these. */
    static final List<Building> BUILDINGS = buildings();
    static final String STABLE = "stable";
    /** Spawn pools of every stable; besides these a stable may use the villager pool of its own style. */
    static final Set<String> SPAWN_POOLS = Set.of(NS + ":village/common/horses", NS + ":village/common/mounted_guards",
            NS + ":village/common/camels", NS + ":village/common/mounted_camel_guards", CATS);
    static final String SPAWN_NAME = "minecraft:bottom";
    static final int STABLE_MAX_WIDTH = 17, STABLE_MAX_SIDE = 9, STABLE_MAX_DEPTH = 14, STABLE_MAX_MARKERS = 2;

    static List<Building> buildings() {
        List<Building> list = new ArrayList<>();
        for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy"))
            for (String type : List.of("barracks", "guard_tower", "armoury")) {
                if (type.equals("barracks") && (style.equals("snowy") || style.equals("savanna") || style.equals("taiga")) || style.equals("taiga") && type.equals("armoury") || style.equals("savanna") && type.equals("guard_tower")) list.add(new Building(style, type, "_1"));
                else if (style.equals("plains") && type.equals("guard_tower")) {
                    list.add(new Building(style, type, "_1"));
                    list.add(new Building(style, type, "_2"));
                } else list.add(new Building(style, type));
            }
        for (String style : List.of("plains", "desert")) list.add(new Building(style, STABLE));
        for (String style : CELLAR_STYLES) list.add(new Building(style, CELLAR));
        return List.copyOf(list);
    }
    /** Entities that belong to a building. Anything else in a save (guards, dropped items, ...) is dropped. */
    static final Set<String> KEEP_ENTITIES = Set.of("minecraft:armor_stand", "minecraft:item_frame",
            "minecraft:glow_item_frame", "minecraft:painting", "minecraft:cushion");
    static final Set<String> GROUND = Set.of("minecraft:dirt", "minecraft:grass_block", "minecraft:coarse_dirt",
            "minecraft:smooth_stone", "minecraft:podzol", "minecraft:sand", "minecraft:snow_block", "minecraft:red_sand");
    /**
     * Ground blocks a building ships at y=0 although they are in {@link #GROUND}: the sand of the desert barracks, because
     * their processor list changes it, and everything but grass in the stables, where it is real floor.
     */
    static final Set<String> STABLE_GROUND = Set.of("minecraft:dirt", "minecraft:coarse_dirt", "minecraft:smooth_stone",
            "minecraft:podzol", "minecraft:sand", "minecraft:snow_block", "minecraft:red_sand");
    static final Map<String, Set<String>> KEEP_GROUND = Map.of("desert/barracks", Set.of("minecraft:sand"),
            "savanna/armoury", Set.of("minecraft:coarse_dirt"),
            "plains/stable", STABLE_GROUND, "desert/stable", STABLE_GROUND);
    /** Buildings saved with air instead of ground around them at y=0. Not the savanna tower on stilts: y=0 is inside it, and plants are only cleared in air cells. */
    static final Set<String> DROP_GROUND_AIR = Set.of("savanna/armoury");
    /** Ground cells (x0, x1, z0, z1, inclusive) that become the lime_wool marker instead of being dropped, per building. */
    static final Map<String, int[]> MARKED_GROUND = Map.of("plains/armoury", new int[]{0, 2, 1, 9});
    static final String MARKER_BLOCK = "minecraft:lime_wool";
    /** Chests whose loot table depends on where they stand ("style/type x,y,z"): the desert stable's fletcher room. */
    static final Map<String, String> CHEST_TABLES = Map.of("desert/stable 11,1,7", "stable_fletcher");
    /** The loot of every decorated pot, whatever the building. */
    static final String POT_TABLE = NS + ":pots/village/decorated_pot";

    public static void main(String[] args) throws IOException {
        Path importDir = null, validateDir = null;
        String only = null;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--selftest" -> {
                    selftest();
                    return;
                }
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
        for (Building b : BUILDINGS) build(b, used, report);
        System.out.print(report);
        if (validateDir != null) validate(validateDir, used);
    }

    static void usage() {
        System.err.println("usage: java tools/structures/GenStructures.java [--import [DIR] [--only STYLE/TYPE]] [--validate BLOCKSTATES_DIR] | --selftest | --dump FILE.nbt");
        System.exit(2);
    }

    /**
     * Copies <style>/<type>.nbt of the listed buildings, or just of {@code only}, from {@code dir} to
     * hand_built/<style>_<type>.nbt, byte for byte.
     */
    static void importSaves(Path dir, String only) throws IOException {
        Files.createDirectories(HAND_BUILT);
        List<Building> buildings = BUILDINGS.stream().filter(b -> only == null || only.equals(b.name())).toList();
        if (buildings.isEmpty()) throw new IOException("import: no building named " + only);
        for (Building b : buildings) {
            Path from = dir.resolve(b.style()).resolve(b.file() + ".nbt");
            if (!Files.exists(from)) throw new IOException("import: missing " + from);
        }
        for (Building b : buildings) {
            Path from = dir.resolve(b.style()).resolve(b.file() + ".nbt"), to = HAND_BUILT.resolve(b.style() + "_" + b.file() + ".nbt");
            boolean same = Files.exists(to) && Files.mismatch(from, to) == -1;
            Files.copy(from, to, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("import " + from + " -> " + to + (same ? " (unchanged)" : ""));
        }
    }

    // ------------------------------------------------------------------ build one template

    static void build(Building b, Set<String> used, StringBuilder report) throws IOException {
        String style = b.style(), type = b.type(), name = b.name();
        Path file = HAND_BUILT.resolve(style + "_" + b.file() + ".nbt");
        if (!Files.exists(file))
            throw new IOException(name + ": missing hand build " + file + " (run with --import to copy it from the test world)");
        Grid g = load(file);
        if (g.dataVersion != DATA_VERSION)
            System.out.println("warning: " + file + " has DataVersion " + g.dataVersion + ", expected " + DATA_VERSION);
        Summary s = new Summary();
        cleanBlocks(g, KEEP_GROUND.getOrDefault(name, Set.of()), MARKED_GROUND.get(name), s);
        if (DROP_GROUND_AIR.contains(name)) dropGroundAir(g, s);
        cleanEntities(g, s);
        cleanBlockEntities(g, style, type, s);
        checks(g, type, name, s);
        g.finish();
        write(style, b.file(), g, used, s);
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
        final Map<String, Integer> spawns = new TreeMap<>();

        String render(String name, Grid g) {
            StringBuilder sb = new StringBuilder();
            sb.append(name).append("  size ").append(g.sx).append('x').append(g.sy).append('x').append(g.sz).append('\n');
            sb.append("  entities dropped (").append(droppedEntities.size()).append("): ").append(droppedEntities.isEmpty() ? "-" : String.join("; ", droppedEntities)).append('\n');
            sb.append("  entities kept: ").append(keptEntities.isEmpty() ? "-" : keptEntities).append('\n');
            sb.append("  blocks dropped: ").append(ground).append(" ground at y=0, ").append(structureBlocksDropped).append(" save structure blocks\n");
            sb.append("  jigsaws: ").append(jigsaws.isEmpty() ? "none" : String.join("; ", jigsaws)).append('\n');
            if (!spawns.isEmpty()) sb.append("  spawn jigsaws: ").append(spawns).append('\n');
            for (String c : containers) sb.append("  ").append(c).append('\n');
            sb.append("  shelves ").append(shelves).append(", chiseled bookshelves ").append(bookshelves)
                    .append(", beds ").append(beds.isEmpty() ? "-" : beds).append('\n');
            return sb.toString();
        }
    }

    /** Drops the save structure block and the ground under the build, except the ground blocks in {@code keep}. */
    static void cleanBlocks(Grid g, Set<String> keep, Summary s) { cleanBlocks(g, keep, null, s); }

    /** As above; grass and dirt inside {@code marked} (x0, x1, z0, z1) at y=0 become {@link #MARKER_BLOCK}. */
    static void cleanBlocks(Grid g, Set<String> keep, int[] marked, Summary s) {
        for (int x = 0; x < g.sx; x++) for (int y = 0; y < g.sy; y++) for (int z = 0; z < g.sz; z++) {
            String b = g.get(x, y, z);
            if (b == null) continue;
            if (b.startsWith("minecraft:structure_block") && !b.contains("mode=data")) {
                g.set(x, y, z, y == 0 ? null : "air");
                s.structureBlocksDropped++;
            } else if (y == 0 && marked != null && x >= marked[0] && x <= marked[1] && z >= marked[2] && z <= marked[3]
                    && (idOf(b).equals("minecraft:grass_block") || idOf(b).equals("minecraft:dirt"))) {
                g.set(x, y, z, MARKER_BLOCK);
                s.ground.merge("marked " + idOf(b).substring(10), 1, Integer::sum);
            } else if (y == 0 && GROUND.contains(idOf(b)) && !keep.contains(idOf(b))) {
                g.set(x, y, z, null);
                s.ground.merge(idOf(b).substring(10), 1, Integer::sum);
            }
        }
    }

    /** Drops the air at y=0, so nothing of the build touches the terrain around it. */
    static void dropGroundAir(Grid g, Summary s) {
        for (int x = 0; x < g.sx; x++) for (int z = 0; z < g.sz; z++) {
            String b = g.get(x, 0, z);
            if (b == null || !idOf(b).equals("minecraft:air")) continue;
            g.set(x, 0, z, null);
            s.ground.merge("air", 1, Integer::sum);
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
            if (isEntrance(g, x, y, z)) jigsawY = Math.min(jigsawY, y);
        if (jigsawY == Integer.MAX_VALUE && !type.equals(CELLAR)) throw new IllegalStateException(style + "/" + type + ": has no entrance jigsaw");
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
                    String table = lootTable(style, type, id, x, y, z, jigsawY);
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
                    // the mod spawns the armoury's villagers itself (ArmouryVillagers)
                    if (type.equals("armoury") && nbt != null && String.valueOf(nbt.get("pool")).endsWith("/villagers")) {
                        g.set(x, y, z, String.valueOf(nbt.get("final_state")));
                        g.nbt.remove(key);
                        s.jigsaws.add(x + "," + y + "," + z + " villager jigsaw dropped");
                        continue;
                    }
                    // the armoury's connector is down_east; any other top would turn the cellar against its armoury
                    if (type.equals(CELLAR)) g.blocks[x][y][z] = b = "minecraft:jigsaw[orientation=up_east]"; // set() would drop its nbt
                    if (!type.equals(CELLAR) && !isEntrance(g, x, y, z)) {
                        if (nbt != null) s.spawns.merge(String.valueOf(nbt.get("pool")), 1, Integer::sum);
                        continue;
                    }
                    String finalState = style.equals("snowy") && (type.equals("barracks") || type.equals("guard_tower")) ? "minecraft:spruce_planks" : null;
                    if (style.equals("taiga") && type.equals("barracks")) finalState = "minecraft:spruce_stairs[facing=east,half=bottom]";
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

    static boolean isEntrance(Grid g, int x, int y, int z) {
        String b = g.get(x, y, z);
        Map<String, Object> nbt = g.nbt.get(key(x, y, z));
        return b != null && idOf(b).equals("minecraft:jigsaw") && nbt != null && ENTRANCE.equals(nbt.get("name"));
    }

    /** A stable's tables may be generated after its template, so a missing one is only a warning there. */
    static void requireTable(String style, String type, String table) {
        if (Files.exists(LOOT_ROOT.resolve(table.substring(NS.length() + 1) + ".json"))) return;
        String message = style + "/" + type + ": loot table " + table + " has no file under " + LOOT_ROOT
                + " (run tools/loot/GenLootTables.java)";
        if (!type.equals(STABLE)) throw new IllegalStateException(message);
        System.out.println("warning: " + message);
    }

    /**
     * The loot table of a container, by rule (the coordinates of the old saves do not matter):
     * chest and trapped chest: chests/village/&lt;style&gt;/&lt;type&gt; (except those in {@link #CHEST_TABLES}); barrel in a barracks: barracks_loft on the upper floor
     * (y at least the lowest jigsaw's y + 3, the loft), else barracks; barrel in a tower or armoury: that building's barrel table;
     * barrel in a stable: stable_loft on the upper floor, else stable.
     */
    static String lootTable(String style, String type, String block, int x, int y, int z, int jigsawY) {
        String path;
        if (!block.equals("minecraft:barrel")) path = "chests/village/" + style + "/" + CHEST_TABLES.getOrDefault(style + "/" + type + " " + key(x, y, z), type);
        else if (type.equals("barracks")) path = "barrels/village/" + style + "/" + (y >= jigsawY + 3 ? "barracks_loft" : "barracks");
        else if (type.equals(STABLE)) path = "barrels/village/" + style + "/" + (y >= jigsawY + 3 ? "stable_loft" : "stable");
        else path = "barrels/village/" + style + "/" + type;
        return NS + ":" + path;
    }

    // ------------------------------------------------------------------ checks

    @SuppressWarnings("unchecked")
    static void checks(Grid g, String type, String name, Summary s) {
        boolean stable = type.equals(STABLE);
        List<String> problems = new ArrayList<>();
        boolean cellar = type.equals(CELLAR);
        int jigsaws = 0, markers = 0;
        for (int x = 0; x < g.sx; x++) for (int y = 0; y < g.sy; y++) for (int z = 0; z < g.sz; z++) {
            String b = g.get(x, y, z);
            if (b == null) continue;
            String id = idOf(b);
            Map<String, Object> nbt = g.nbt.get(key(x, y, z));
            String at = id + " at " + x + "," + y + "," + z;
            if (id.equals("minecraft:jigsaw")) {
                if (stable && nbt != null && SPAWN_NAME.equals(nbt.get("name"))) {
                    if (!b.contains("orientation=up_")) problems.add("spawn jigsaw is not facing up: " + at);
                    String pool = String.valueOf(nbt.get("pool")), style = name.substring(0, name.indexOf('/'));
                    if (!SPAWN_POOLS.contains(pool) && !pool.equals("minecraft:village/" + style + "/villagers"))
                        problems.add("spawn jigsaw with pool " + nbt.get("pool") + ": " + at);
                    if (!(nbt.get("final_state") instanceof String f) || f.isEmpty())
                        problems.add("spawn jigsaw without final_state: " + at);
                } else if (cellar) {
                    jigsaws++;
                    if (nbt == null || !CELLAR_CONNECTOR.equals(nbt.get("name")) || y != g.sy - 1
                            || !String.valueOf(nbt.get("final_state")).startsWith("minecraft:ladder["))
                        problems.add("cellar jigsaw must be named " + CELLAR_CONNECTOR + ", be in the top layer and turn into a ladder: " + at);
                } else if (nbt != null && CELLAR_CONNECTOR.equals(nbt.get("target"))) {
                    if (y != 0 || !b.contains("orientation=down_east")) problems.add("cellar connector must be down_east at y=0: " + at);
                } else if (stable || nbt == null || !CATS.equals(nbt.get("pool"))) {
                    jigsaws++;
                    if (nbt == null || !ENTRANCE.equals(nbt.get("name")) || !ENTRANCE.equals(nbt.get("target")))
                        problems.add("jigsaw is not an entrance (name/target " + ENTRANCE + "): " + at);
                    else if (stable) checkSize(g, b, x, z, problems);
                }
            }
            if (nbt != null && MARKER.equals(nbt.get("metadata"))) markers++;
            if (id.equals("minecraft:chest") || id.equals("minecraft:trapped_chest") || id.equals("minecraft:barrel")
                    || id.equals("minecraft:decorated_pot")) {
                if (nbt == null || !(nbt.get("LootTable") instanceof String)) problems.add("container without LootTable: " + at);
                else if (nbt.containsKey("Items")) problems.add("container with Items: " + at);
            }
        }
        if (jigsaws < 1) problems.add("has no entrance jigsaw, needs at least 1");
        if (stable && jigsaws > 1) problems.add("has " + jigsaws + " entrance jigsaws, a stable needs 1");
        if (!cellar && (stable ? markers > STABLE_MAX_MARKERS : markers < 1)) problems.add("has " + markers + " guard spawn markers, needs "
                + (stable ? "at most " + STABLE_MAX_MARKERS : "at least 1"));
        for (Map<String, Object> e : g.entities) {
            String id = String.valueOf(((Map<String, Object>) e.get("nbt")).get("id"));
            if (!KEEP_ENTITIES.contains(id)) problems.add("entity outside the allowlist: " + id);
        }
        if (!problems.isEmpty()) throw new IllegalStateException(name + ": " + String.join("; ", problems));
    }

    /** Stable size limits, seen from the entrance jigsaw at x, z. */
    static void checkSize(Grid g, String entrance, int x, int z, List<String> problems) {
        Matcher m = Pattern.compile("orientation=(north|south|east|west)_").matcher(entrance);
        if (!m.find()) {
            problems.add("entrance does not point sideways: " + entrance);
            return;
        }
        String front = m.group(1);
        boolean alongZ = front.equals("north") || front.equals("south");
        int width = alongZ ? g.sx : g.sz, offset = alongZ ? x : z;
        int entranceDepth = switch (front) { // entrance layer to the back
            case "north" -> g.sz - z;
            case "south" -> z + 1;
            case "west" -> g.sx - x;
            default -> x + 1;
        };
        if (width > STABLE_MAX_WIDTH) problems.add("too wide: " + width + ", at most " + STABLE_MAX_WIDTH);
        int side = Math.max(offset, width - 1 - offset);
        if (side > STABLE_MAX_SIDE) problems.add("entrance has " + side + " blocks on one side, at most " + STABLE_MAX_SIDE);
        if (entranceDepth > STABLE_MAX_DEPTH)
            problems.add("too deep: " + entranceDepth + " from the entrance layer to the back, at most " + STABLE_MAX_DEPTH);
    }

    static String key(int x, int y, int z) { return x + "," + y + "," + z; }

    // ------------------------------------------------------------------ self test

    static void selftest() {
        expect(testStable(12, 14, 9), null);
        expect(put(testStable(12, 14, 9), 2, "up_north", SPAWN_NAME, "minecraft:village/plains/houses"), "with pool");
        expect(put(testStable(12, 14, 9), 2, "north_up", SPAWN_NAME, "minecraft:village/common/cats"), "not facing up");
        Grid noState = put(testStable(12, 14, 9), 2, "up_north", SPAWN_NAME, "minecraft:village/common/cats");
        noState.nbt.get(key(2, 0, 2)).put("final_state", "");
        expect(noState, "without final_state");
        expect(testStable(12, 18, 9), "too wide");
        expect(testStable(15, 14, 9), null); // 14 deep from the entrance layer
        expect(testStable(16, 14, 9), "too deep");
        expect(markers(testStable(12, 14, 9), 2), null);
        expect(markers(testStable(12, 14, 9), 3), "has 3 guard spawn markers");
        for (String pool : List.of("camels", "mounted_camel_guards"))
            expect(put(testStable(12, 14, 9), 2, "up_north", SPAWN_NAME, NS + ":village/common/" + pool), null);
        expect(put(testStable(12, 14, 9), 2, "up_north", SPAWN_NAME, "minecraft:village/desert/villagers"), "with pool");
        expect(testStable(12, 14, 10), "on one side");
        expect(testStable(12, 14, 2), "on one side");
        expect(put(testStable(12, 14, 9), 2, "north_up", ENTRANCE, "minecraft:empty"), "has 2 entrance jigsaws");
        Grid desert = new Grid(2, 1, 1);
        desert.set(0, 0, 0, "grass_block");
        desert.set(1, 0, 0, "sand");
        cleanBlocks(desert, KEEP_GROUND.get("desert/stable"), new Summary());
        if (desert.get(0, 0, 0) != null || desert.get(1, 0, 0) == null) throw new IllegalStateException("selftest: desert stable ground");
        for (String type : List.of(STABLE, "barracks")) {
            Grid g = new Grid(3, 1, 1);
            g.set(0, 0, 0, "grass_block");
            g.set(1, 0, 0, "coarse_dirt");
            g.set(2, 0, 0, "smooth_stone");
            cleanBlocks(g, KEEP_GROUND.getOrDefault("plains/" + type, Set.of()), new Summary());
            boolean keeps = type.equals(STABLE);
            if (g.get(0, 0, 0) != null || (g.get(1, 0, 0) != null) != keeps || (g.get(2, 0, 0) != null) != keeps)
                throw new IllegalStateException("selftest: ground cleanup of " + type);
        }
        Grid arm = new Grid(11, 2, 11);
        for (int x = 0; x < 11; x++) for (int z = 0; z < 11; z++) arm.set(x, 0, z, "grass_block");
        arm.set(0, 0, 6, "dirt");
        arm.set(5, 0, 5, "andesite");
        cleanBlocks(arm, Set.of(), MARKED_GROUND.get("plains/armoury"), new Summary());
        for (int x = 0; x < 11; x++) for (int z = 0; z < 11; z++) {
            boolean marked = x <= 2 && z >= 1 && z <= 9;
            String b = arm.get(x, 0, z);
            if (marked ? !MARKER_BLOCK.equals(b) : (x == 5 && z == 5 ? b == null : b != null))
                throw new IllegalStateException("selftest: armoury marker at " + x + "," + z + ": " + b);
        }
        // variants: file names and rules
        Building t2 = new Building("plains", "guard_tower", "_2");
        if (!t2.name().equals("plains/guard_tower_2") || !t2.file().equals("guard_tower_2") || !t2.type().equals("guard_tower"))
            throw new IllegalStateException("selftest: variant names");
        if (new Building("plains", "barracks").name().equals("plains/barracks_1") || !new Building("plains", "barracks").file().equals("barracks"))
            throw new IllegalStateException("selftest: building without variant");
        for (String n : List.of("plains/guard_tower_1", "plains/guard_tower_2", "savanna/barracks_1", "taiga/barracks_1", "taiga/armoury_1"))
            if (BUILDINGS.stream().noneMatch(b -> b.name().equals(n))) throw new IllegalStateException("selftest: missing " + n);
        if (BUILDINGS.stream().anyMatch(b -> b.name().equals("plains/guard_tower") || b.name().equals("savanna/barracks") || b.name().equals("taiga/barracks") || b.name().equals("taiga/armoury")))
            throw new IllegalStateException("selftest: a legacy template must not be built");
        if (!lootTable("plains", t2.type(), "minecraft:barrel", 1, 1, 1, 1).equals(NS + ":barrels/village/plains/guard_tower"))
            throw new IllegalStateException("selftest: tower variant loot table");
        Grid savanna = new Grid(4, 2, 1);
        savanna.set(0, 0, 0, "coarse_dirt");
        savanna.set(1, 0, 0, "air");
        savanna.set(2, 0, 0, "grass_block");
        savanna.set(3, 1, 0, "air");
        cleanBlocks(savanna, KEEP_GROUND.get("savanna/armoury"), new Summary());
        dropGroundAir(savanna, new Summary());
        if (savanna.get(0, 0, 0) == null || savanna.get(1, 0, 0) != null || savanna.get(2, 0, 0) != null || savanna.get(3, 1, 0) == null)
            throw new IllegalStateException("selftest: savanna armoury ground");
        System.out.println("selftest passed");
    }

    /** A minimal stable of the given size, with the entrance facing north in the second layer and one cat jigsaw. */
    static Grid testStable(int sz, int sx, int entranceX) {
        Grid g = new Grid(sx, 2, sz);
        jigsaw(g, entranceX, 1, 1, "north_up", ENTRANCE, "minecraft:empty");
        jigsaw(g, 0, 0, 2, "up_north", SPAWN_NAME, "minecraft:village/common/cats");
        return g;
    }

    /** Adds guard spawn markers along the front of the upper layer. */
    static Grid markers(Grid g, int count) {
        for (int x = 0; x < count; x++) {
            g.set(x, 1, 0, "structure_block[mode=data]");
            g.nbt.put(key(x, 1, 0), new LinkedHashMap<>(Map.of("metadata", MARKER)));
        }
        return g;
    }

    /** Adds a second jigsaw at 2,0,2. */
    static Grid put(Grid g, int x, String orientation, String name, String pool) {
        jigsaw(g, x, 0, 2, orientation, name, pool);
        return g;
    }

    static void jigsaw(Grid g, int x, int y, int z, String orientation, String name, String pool) {
        g.set(x, y, z, "jigsaw[orientation=" + orientation + "]");
        g.nbt.put(key(x, y, z), new LinkedHashMap<>(Map.of("name", name, "target", name, "pool", pool, "final_state", "minecraft:air")));
    }

    static void expect(Grid g, String problem) {
        String got = null;
        try {
            checks(g, STABLE, "plains/stable", new Summary());
        } catch (IllegalStateException e) {
            got = e.getMessage();
        }
        if (problem == null ? got != null : got == null || !got.contains(problem))
            throw new IllegalStateException("selftest: expected " + problem + ", got " + got);
    }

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

    static void write(String style, String file, Grid g, Set<String> used, Summary s) throws IOException {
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

        Path path = OUT.resolve(style).resolve(file + ".nbt");
        Files.createDirectories(path.getParent());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(path))))) {
            out.writeByte(10);
            out.writeUTF("");
            writePayload(out, root);
        }
        System.out.println("wrote " + path + " (" + g.sx + "x" + g.sy + "x" + g.sz + ", " + pal.size() + " states, "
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
