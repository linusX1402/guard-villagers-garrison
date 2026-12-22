/*
 * Generates the village buildings of Guard Villagers: Garrison as vanilla structure templates.
 *
 * 15 pieces = 3 types (barracks, guard_tower, armoury) x 5 village styles (plains, desert, savanna, taiga, snowy).
 * Output: src/main/resources/data/guardvillagersgarrison/structure/village/<biome>/<type>.nbt
 *
 * Run from the repository root (plain JDK 25, no build, no dependencies):
 *
 *     java tools/structures/GenStructures.java                  generate all 15 files
 *     java tools/structures/GenStructures.java --dump FILE.nbt  print size, palette and special blocks of a template
 *     java tools/structures/GenStructures.java --validate DIR   also check every block id and property name against
 *                                                               the vanilla blockstate jsons in DIR (assets/minecraft/blockstates
 *                                                               extracted from build/moddev/artifacts/minecraft-patched-*-merged.jar)
 *
 * Where each piece comes from:
 * - Hand builds: tools/structures/hand_built/<biome>_<type>.nbt, saved in game with a structure block. If a file exists
 *   for a piece it is the base of that piece, so hand work survives regeneration. Today: plains_barracks.
 * - The barracks of the other four styles are the plains hand build with the plains blocks swapped for the style's
 *   blocks (SWAP), plus a style touch: flat roof with parapet for desert, snow on the roof for snowy.
 * - Towers and armouries are built in code below with the same vocabulary as the hand build: stone walls in a log
 *   frame, beam ring with protruding beam ends, fence-bar windows, gable roof with a thick eave (stairs over
 *   upside-down stairs), slab finials on the ridge ends, hanging lanterns under the overhang.
 *
 * Every finished piece gets, unless the hand build already has them:
 * - A jigsaw on the doorstep at walking level, pointing out of the building: name/target minecraft:building_entrance,
 *   pool minecraft:empty, joint aligned, final_state minecraft:structure_void (fields copied from vanilla houses).
 *   Village streets attach to it.
 * - The scribe's desk (guardvillagersgarrison:garrison_board) in the barracks.
 * - Guard spawn markers: data structure blocks with metadata "guardvillagersgarrison:guard_spawn" at walking level,
 *   exactly 2 per building (checked when writing). Vanilla never places structure blocks from templates; the mod's
 *   GuardSpawns turns each marker into one guard with better gear and clears the spot.
 * - Chest loot: every chest without own items or loot table gets the LootTable tag of its building type (CHEST_LOOT,
 *   tables in src/main/resources/data/guardvillagersgarrison/loot_table/chests/village/). See docs/loot-tables.md.
 * Cleanup of hand builds: the structure block used to save them and the ground under them (dirt, grass, smooth stone)
 * are dropped; cells left out are structure void, so the village terrain stays.
 *
 * y=0 is the foundation and floor layer and sits at street level; people walk at y=1. Panes and fences get their
 * connection properties here, because worldgen places templates without shape updates. Since 26.x palette entries are
 * {id, properties}, not the old {Name, Properties}; old keys load as air (the loader below reads both).
 *
 * To edit a piece by hand: load it in a creative world with a structure block (mode Load, name e.g.
 * guardvillagersgarrison:village/plains/guard_tower), rebuild it, save it, and copy the .nbt from the world's
 * generated/<namespace>/structure folder to tools/structures/hand_built/<biome>_<type>.nbt. Then run this script.
 * For a hand-built barracks other than the plains sample, check entrance, desk and marker coordinates in barracks().
 */

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class GenStructures {
    /** world_version of Minecraft 26.4.1 (version.json in the Minecraft jar). */
    static final int DATA_VERSION = 5141;
    static final String MARKER = "guardvillagersgarrison:guard_spawn";
    static final String BOARD = "guardvillagersgarrison:garrison_board";
    static final Path OUT = Path.of("src/main/resources/data/guardvillagersgarrison/structure/village");
    static final Path HAND_BUILT = Path.of("tools/structures/hand_built");

    public static void main(String[] args) throws IOException {
        if (args.length == 2 && args[0].equals("--dump")) {
            dump(Path.of(args[1]));
            return;
        }
        Path validateDir = args.length == 2 && args[0].equals("--validate") ? Path.of(args[1]) : null;
        Set<String> used = new TreeSet<>();
        for (Style s : Style.ALL) {
            write(s, "barracks", barracks(s), used);
            write(s, "guard_tower", handBuiltOr(s, "guard_tower", () -> tower(s)), used);
            write(s, "armoury", handBuiltOr(s, "armoury", () -> armoury(s)), used);
        }
        if (validateDir != null) validate(validateDir, used);
    }

    interface Builder { Grid build() throws IOException; }

    static Grid handBuiltOr(Style s, String type, Builder fallback) throws IOException {
        Path file = HAND_BUILT.resolve(s.name() + "_" + type + ".nbt");
        if (!Files.exists(file)) return fallback.build();
        Grid g = load(file);
        cleanHandBuilt(g);
        System.out.println("  " + s.name() + " " + type + ": hand build " + file + " (add jigsaw and markers yourself)");
        return g;
    }

    // ------------------------------------------------------------------ styles

    record Style(String name, String wall, String frame, String planks, String stairs, String slab, String fence,
                 String door, String bed, boolean flat) {
        static final List<Style> ALL = List.of(
                new Style("plains", "stone_bricks", "oak_log", "oak_planks", "oak_stairs", "oak_slab", "oak_fence",
                        "oak_door", "brown_bed", false),
                new Style("desert", "sandstone", "stripped_jungle_log", "smooth_sandstone", "smooth_sandstone_stairs",
                        "smooth_sandstone_slab", "jungle_fence", "jungle_door", "orange_bed", true),
                new Style("savanna", "terracotta", "acacia_log", "acacia_planks", "acacia_stairs", "acacia_slab",
                        "acacia_fence", "acacia_door", "red_bed", false),
                new Style("taiga", "cobblestone", "spruce_log", "spruce_planks", "spruce_stairs", "spruce_slab",
                        "spruce_fence", "spruce_door", "green_bed", false),
                new Style("snowy", "snow_block", "stripped_spruce_log", "spruce_planks", "spruce_stairs", "spruce_slab",
                        "spruce_fence", "spruce_door", "light_blue_bed", false));

        /** Block of this style that takes the place of a block of the plains hand build. */
        String swap(String plainsId) {
            return switch (plainsId) {
                case "minecraft:stone_bricks" -> mc(wall);
                case "minecraft:oak_log" -> mc(frame);
                case "minecraft:oak_planks" -> mc(planks);
                case "minecraft:oak_stairs" -> mc(stairs);
                case "minecraft:oak_slab" -> mc(slab);
                case "minecraft:oak_fence" -> mc(fence);
                case "minecraft:oak_door" -> mc(door);
                case "minecraft:brown_bed" -> mc(bed);
                default -> plainsId;
            };
        }
    }

    static String mc(String id) { return id.contains(":") ? id : "minecraft:" + id; }

    // ------------------------------------------------------------------ barracks (from the hand build)

    /**
     * The plains hand build (10 x 9 x 13): 7 x 10 stone house in an oak frame, entrance arch in the west wall at z 5..6,
     * front room with ladder to the loft and a bench, back room with four beds behind an inner door, loft under the
     * roof. Coordinates below belong to that build.
     */
    static Grid barracks(Style s) throws IOException {
        Path own = HAND_BUILT.resolve(s.name() + "_barracks.nbt");
        boolean ownBuild = Files.exists(own);
        Grid g = load(ownBuild ? own : HAND_BUILT.resolve("plains_barracks.nbt"));
        cleanHandBuilt(g);
        if (!ownBuild) {
            g.replaceIds(s::swap);
            if (s.flat()) flattenBarracks(g, s);
        }
        // light for the loft (the hand build leaves it dark, so mobs could spawn there)
        if (isAir(g.get(5, 6, 4)) && !isAir(g.get(5, 7, 4))) g.set(5, 6, 4, "lantern[hanging=true]");
        if (s.name().equals("snowy")) snowOnRoof(g);

        // entrance on the west side: doorstep path and jigsaw in front of the arch
        for (int z = 5; z <= 6; z++) for (int x = 0; x <= 1; x++) if (g.get(x, 0, z) == null) g.set(x, 0, z, "dirt_path");
        if (!g.has("minecraft:jigsaw")) g.jigsaw(0, 1, 5, "west_up");
        // the scribe's desk against the north wall of the front room, facing into the room
        if (!g.has(BOARD)) g.set(5, 1, 3, BOARD + "[facing=south]");
        // one guard in the front room, one in the dormitory
        if (!g.hasMarkers()) for (int[] p : new int[][]{{4, 1, 5}, {5, 1, 9}}) g.marker(p[0], p[1], p[2]);
        return g;
    }

    /** Desert: no pitched roof. The loft floor becomes a flat roof with a parapet; the ladder leads onto it. */
    static void flattenBarracks(Grid g, Style s) {
        int x0 = 2, x1 = 8, z0 = 2, z1 = 11, top = 4;
        for (int x = 0; x < g.sx; x++) for (int z = 0; z < g.sz; z++) {
            for (int y = top + 1; y < g.sy; y++) g.set(x, y, z, "air");
            String b = g.get(x, top, z);
            if (b == null) continue;
            boolean inside = x >= x0 && x <= x1 && z >= z0 && z <= z1;
            String id = idOf(b);
            if (inside && id.endsWith("_slab")) g.set(x, top, z, s.planks);
            else if (!inside && id.endsWith("_stairs")) g.set(x, top, z, s.slab + "[type=top]");
        }
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edgeX = x == x0 || x == x1, edgeZ = z == z0 || z == z1;
            if (edgeX && edgeZ) g.set(x, top + 1, z, s.wall);
            else if (edgeX || edgeZ) g.set(x, top + 1, z, s.slab + "[type=bottom]");
        }
    }

    /** Snow layers on every full-topped roof block that has open sky above it: ridge, eave slabs, finials. */
    static void snowOnRoof(Grid g) {
        for (int x = 0; x < g.sx; x++) for (int z = 0; z < g.sz; z++) {
            int top = -1;
            for (int y = g.sy - 1; y >= 0; y--) if (!isAir(g.get(x, y, z))) { top = y; break; }
            if (top < 4 || top + 1 >= g.sy) continue;
            String b = g.get(x, top, z), id = idOf(b);
            boolean fullTop = (id.endsWith("_slab") && !b.contains("type=bottom")) || id.endsWith("_planks") || id.endsWith("_log");
            if (fullTop) g.set(x, top + 1, z, "snow[layers=1]");
        }
    }

    // ------------------------------------------------------------------ guard tower

    /**
     * 9 x 19 x 9. A 5 x 5 stone shaft (x 2..6, z 2..6) in a log frame with a beam band, door in the north wall, ladder up
     * the back wall to a 7 x 7 lookout (x 1..7, z 1..7) carried on upside-down stairs, fence railing, corner posts and a
     * gable roof with eaves. Desert gets a flat roof with a parapet instead.
     */
    static Grid tower(Style s) {
        Grid g = new Grid(9, 19, 9);
        int x0 = 2, x1 = 6, z0 = 2, z1 = 6, deck = 10, doorX = 4;
        floor(g, s, x0, x1, z0, z1);
        wallBox(g, s, x0, x1, z0, z1, 1, deck - 1, new int[0], new int[0]);
        beamRing(g, s, x0, x1, z0, z1, 5, false);
        beamRing(g, s, x0, x1, z0, z1, deck - 1, false);
        for (int y : new int[]{3, 7}) {
            g.set(x0, y, 4, s.fence); g.set(x1, y, 4, s.fence); g.set(4, y, z1, s.fence);
        }
        g.set(doorX, 7, z0, s.fence);
        door(g, s, doorX, z0);
        // door hood with a lantern beside it
        for (int x = doorX - 1; x <= doorX + 1; x++) g.set(x, 3, z0 - 1, s.slab + "[type=top]");
        g.set(doorX + 1, 2, z0 - 1, "lantern[hanging=true]");
        for (int y = 1; y <= deck; y++) g.set(doorX, y, z1 - 1, "ladder[facing=north]");

        // corbels under the deck
        for (int i = x0; i <= x1; i++) {
            g.set(i, deck - 1, z0 - 1, s.stairs + "[facing=south,half=top]");
            g.set(i, deck - 1, z1 + 1, s.stairs + "[facing=north,half=top]");
            g.set(x0 - 1, deck - 1, i, s.stairs + "[facing=east,half=top]");
            g.set(x1 + 1, deck - 1, i, s.stairs + "[facing=west,half=top]");
        }
        int d0 = 1, d1 = 7;
        for (int x = d0; x <= d1; x++) for (int z = d0; z <= d1; z++)
            if (!(x == doorX && z == z1 - 1)) g.set(x, deck, z, s.planks);
        for (int x = d0; x <= d1; x++) for (int z = d0; z <= d1; z++) {
            boolean edgeX = x == d0 || x == d1, edgeZ = z == d0 || z == d1;
            if (edgeX && edgeZ) for (int y = deck + 1; y <= deck + 3; y++) g.set(x, y, z, axis(s.frame, "y"));
            else if (edgeX || edgeZ) g.set(x, deck + 1, z, s.fence);
        }
        int beam = deck + 4;
        if (s.flat()) {
            beamRing(g, s, d0, d1, d0, d1, beam, true);
            for (int x = d0 + 1; x < d1; x++) for (int z = d0 + 1; z < d1; z++) g.set(x, beam, z, s.planks);
            parapet(g, s, d0, d1, d0, d1, beam + 1);
        } else {
            beamRing(g, s, d0, d1, d0, d1, beam, true);
            gableRoof(g, s, d0, d1, d0, d1, beam, s.planks, false);
        }
        for (int[] p : new int[][]{{4, d0}, {4, d1}, {d0, 4}, {d1, 4}}) g.set(p[0], beam - 1, p[1], "lantern[hanging=true]");
        g.set(x0 + 1, 3, 3, "wall_torch[facing=east]");
        g.set(x1 - 1, 7, 3, "wall_torch[facing=west]");
        g.set(x1 - 1, 1, 3, "chest[facing=west]"); // supplies, filled by the guard_tower loot table
        if (s.name().equals("snowy")) snowOnRoof(g);

        for (int z = 0; z < z0; z++) g.set(doorX, 0, z, "dirt_path");
        g.jigsaw(doorX, 1, 0, "north_up");
        g.marker(3, 1, 3);
        g.marker(3, deck + 1, 3);
        return g;
    }

    // ------------------------------------------------------------------ armoury

    /**
     * 11 x 10 x 10. A 9 x 7 smithy (x 1..9, z 2..8) in the barracks' vocabulary: stone walls in a log frame, door in the
     * north wall, gable roof (ridge north-south) with a tie beam, chimney through the back of the roof, work stations
     * along the back wall, storage and two armour stands along the sides. Desert gets a flat roof with a parapet.
     */
    static Grid armoury(Style s) {
        Grid g = new Grid(11, 10, 10);
        int x0 = 1, x1 = 9, z0 = 2, z1 = 8, top = 4, doorX = 5;
        floor(g, s, x0, x1, z0, z1);
        wallBox(g, s, x0, x1, z0, z1, 1, top - 1, new int[]{3, 7}, new int[]{5});
        beamRing(g, s, x0, x1, z0, z1, top, true);
        for (int x = x0 + 1; x < x1; x++) g.set(x, top, 5, axis(s.frame, "x")); // tie beam
        if (s.flat()) {
            for (int x = x0 + 1; x < x1; x++) for (int z = z0 + 1; z < z1; z++) if (z != 5) g.set(x, top, z, s.planks);
            parapet(g, s, x0, x1, z0, z1, top + 1);
        } else {
            gableRoof(g, s, x0, x1, z0, z1, top, s.wall, true);
        }
        // windows
        g.set(2, 2, z0, s.fence); g.set(8, 2, z0, s.fence);
        for (int z : new int[]{3, 7}) { g.set(x0, 2, z, s.fence); g.set(x1, 2, z, s.fence); }
        door(g, s, doorX, z0);
        // chimney behind the forge, through the roof
        int chimneyTop = s.flat() ? top + 3 : g.sy - 1;
        for (int y = 0; y <= chimneyTop; y++) g.set(doorX, y, z1 + 1, s.wall);
        g.set(doorX, chimneyTop, z1 + 1, "campfire[lit=false,facing=north]");

        // back wall: work stations
        String[] back = {"smithing_table", "chest[facing=north]", "barrel[facing=up]", "blast_furnace[facing=north]",
                "barrel[facing=up]", "grindstone[face=floor,facing=north]", "chest[facing=north]"};
        for (int i = 0; i < back.length; i++) g.set(x0 + 1 + i, 1, z1 - 1, back[i]);
        g.set(4, 2, z1 - 1, "lantern");
        g.set(6, 2, z1 - 1, "lantern");
        // west side: anvil and storage
        g.set(2, 1, 3, "barrel[facing=east]");
        g.set(2, 1, 4, "anvil[facing=north]");
        g.set(2, 1, 5, "barrel[facing=up]");
        g.set(2, 2, 5, "barrel[facing=up]");
        g.set(2, 1, 6, "crafting_table");
        // east side: armour stands (entities) and a barrel stack
        g.set(8, 1, 3, "barrel[facing=up]");
        g.armorStand(8, 1, 4, 90f);
        g.armorStand(8, 1, 6, 90f);
        // light
        g.set(3, top - 1, 5, "lantern[hanging=true]");
        g.set(7, top - 1, 5, "lantern[hanging=true]");
        g.set(4, 3, z0 + 1, "wall_torch[facing=south]");
        g.set(x0, top - 1, z0 - 1, "lantern[hanging=true]");
        g.set(x1, top - 1, z0 - 1, "lantern[hanging=true]");
        if (s.name().equals("snowy")) snowOnRoof(g);

        for (int z = 0; z < z0; z++) for (int x = doorX - 1; x <= doorX + 1; x++) g.set(x, 0, z, "dirt_path");
        g.jigsaw(doorX, 1, 0, "north_up");
        g.marker(5, 1, 4);
        g.marker(6, 1, 5);
        return g;
    }

    // ------------------------------------------------------------------ building kit

    /** Foundation: wall block under the walls, planks inside. */
    static void floor(Grid g, Style s, int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++)
            g.set(x, 0, z, x == x0 || x == x1 || z == z0 || z == z1 ? s.wall : s.planks);
    }

    /** Perimeter walls from y0 to y1: log posts at the corners and at the given x (north/south walls) and z (east/west). */
    static void wallBox(Grid g, Style s, int x0, int x1, int z0, int z1, int y0, int y1, int[] postsX, int[] postsZ) {
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edgeX = x == x0 || x == x1, edgeZ = z == z0 || z == z1;
            if (!edgeX && !edgeZ) continue;
            boolean post = (edgeX && edgeZ) || (edgeZ && contains(postsX, x)) || (edgeX && contains(postsZ, z));
            g.set(x, y, z, post ? axis(s.frame, "y") : s.wall);
        }
    }

    /** Ring of horizontal logs; with {@code protrude} the east and west beams stick out one block north and south. */
    static void beamRing(Grid g, Style s, int x0, int x1, int z0, int z1, int y, boolean protrude) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            if (x == x0 || x == x1) g.set(x, y, z, axis(s.frame, "z"));
            else if (z == z0 || z == z1) g.set(x, y, z, axis(s.frame, "x"));
        }
        if (protrude) for (int x : new int[]{x0, x1}) {
            g.set(x, y, z0 - 1, axis(s.frame, "z"));
            g.set(x, y, z1 + 1, axis(s.frame, "z"));
        }
    }

    /**
     * Gable roof over the box x0..x1 / z0..z1 with the ridge running north-south (x1 - x0 must be even), sitting on the
     * beam ring at {@code beam}. Like the hand build: eave of top slabs one block outside the walls, each roof course is
     * a stair with an upside-down stair under its inner side, gable triangles filled with {@code gable} (a fence window
     * in the second course if asked), overhang of one block at both gables, top slabs and bottom slab finials at the
     * ridge ends.
     */
    static void gableRoof(Grid g, Style s, int x0, int x1, int z0, int z1, int beam, String gable, boolean window) {
        int zf = z0 - 1, zb = z1 + 1, mid = (x0 + x1) / 2;
        for (int z = zf; z <= zb; z++) {
            boolean end = z == zf || z == zb;
            g.set(x0 - 1, beam, z, end ? s.stairs + "[facing=east,half=bottom]" : s.slab + "[type=top]");
            g.set(x1 + 1, beam, z, end ? s.stairs + "[facing=west,half=bottom]" : s.slab + "[type=top]");
        }
        for (int k = 0; ; k++) {
            int y = beam + 1 + k, xw = x0 + k, xe = x1 - k, l = xw + 1, r = xe - 1;
            if (xw >= xe) break;
            for (int z = zf; z <= zb; z++) {
                boolean end = z == zf || z == zb, gableRow = z == z0 || z == z1;
                g.set(xw, y, z, s.stairs + "[facing=east,half=bottom]");
                g.set(xe, y, z, s.stairs + "[facing=west,half=bottom]");
                if (l == r) {
                    g.set(l, y, z, end ? s.slab + "[type=top]" : s.planks);
                    if (end && y + 1 < g.sy) g.set(l, y + 1, z, s.slab + "[type=bottom]");
                } else if (gableRow) {
                    for (int x = l; x <= r; x++) g.set(x, y, z, window && k == 1 && x == mid ? s.fence : gable);
                } else {
                    g.set(l, y, z, s.stairs + "[facing=west,half=top]");
                    g.set(r, y, z, s.stairs + "[facing=east,half=top]");
                }
            }
            if (l >= r) break;
        }
    }

    /** Flat-roof parapet: wall block at the corners, bottom slabs between. */
    static void parapet(Grid g, Style s, int x0, int x1, int z0, int z1, int y) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            boolean edgeX = x == x0 || x == x1, edgeZ = z == z0 || z == z1;
            if (edgeX && edgeZ) g.set(x, y, z, s.wall);
            else if (edgeX || edgeZ) g.set(x, y, z, s.slab + "[type=bottom]");
        }
    }

    static void door(Grid g, Style s, int x, int z) {
        g.set(x, 1, z, s.door + "[facing=north,half=lower,hinge=left]");
        g.set(x, 2, z, s.door + "[facing=north,half=upper,hinge=left]");
    }

    static String axis(String block, String axis) {
        return block.endsWith("_log") || block.endsWith("_wood") ? block + "[axis=" + axis + "]" : block;
    }

    static boolean contains(int[] a, int v) {
        for (int i : a) if (i == v) return true;
        return false;
    }

    static boolean isAir(String state) { return state == null || idOf(state).equals("minecraft:air"); }

    // ------------------------------------------------------------------ grid

    static final class Grid {
        final int sx, sy, sz;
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
            nbt.remove(x + "," + y + "," + z);
        }

        String get(int x, int y, int z) {
            if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) return null;
            return blocks[x][y][z];
        }

        boolean has(String id) {
            for (String[][] a : blocks) for (String[] b : a) for (String c : b) if (c != null && idOf(c).equals(id)) return true;
            return false;
        }

        boolean hasMarkers() {
            for (Map<String, Object> t : nbt.values()) if (MARKER.equals(t.get("metadata"))) return true;
            return false;
        }

        /** Swaps block ids, keeping each block's properties. */
        void replaceIds(java.util.function.UnaryOperator<String> swap) {
            for (int x = 0; x < sx; x++) for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) {
                String b = blocks[x][y][z];
                if (b == null) continue;
                String id = idOf(b), to = swap.apply(id);
                if (to.equals(id)) continue;
                String props = b.substring(id.length());
                // logs keep their axis; a log swapped for a block without one drops it
                if (!to.endsWith("_log") && !to.endsWith("_wood") && props.contains("axis=")) props = "";
                blocks[x][y][z] = to + props;
            }
        }

        void jigsaw(int x, int y, int z, String orientation) {
            set(x, y, z, "jigsaw[orientation=" + orientation + "]");
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("joint", "aligned");
            t.put("final_state", "minecraft:structure_void");
            t.put("name", "minecraft:building_entrance");
            t.put("pool", "minecraft:empty");
            t.put("id", "minecraft:jigsaw");
            t.put("target", "minecraft:building_entrance");
            nbt.put(x + "," + y + "," + z, t);
        }

        void marker(int x, int y, int z) {
            String here = get(x, y, z);
            if (!isAir(here)) throw new IllegalStateException("marker on " + here + " at " + x + "," + y + "," + z);
            set(x, y, z, "structure_block[mode=data]");
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("name", "");
            t.put("author", "");
            t.put("metadata", MARKER);
            t.put("posX", 0); t.put("posY", 1); t.put("posZ", 0);
            t.put("sizeX", 0); t.put("sizeY", 0); t.put("sizeZ", 0);
            t.put("rotation", "NONE");
            t.put("mirror", "NONE");
            t.put("mode", "DATA");
            t.put("ignoreEntities", (byte) 1);
            t.put("strict", (byte) 0);
            t.put("powered", (byte) 0);
            t.put("showair", (byte) 0);
            t.put("showboundingbox", (byte) 1);
            t.put("integrity", 1.0f);
            t.put("seed", 0L);
            t.put("id", "minecraft:structure_block");
            nbt.put(x + "," + y + "," + z, t);
        }

        /** An empty armour stand with arms standing on the block (x, y, z); yaw 90 faces west. */
        void armorStand(int x, int y, int z, float yaw) {
            Map<String, Object> n = new LinkedHashMap<>();
            n.put("id", "minecraft:armor_stand");
            n.put("ShowArms", (byte) 1);
            n.put("Rotation", List.of(yaw, 0f));
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("pos", List.of(x + 0.5, (double) y, z + 0.5));
            e.put("blockPos", List.of(x, y, z));
            e.put("nbt", n);
            entities.add(e);
            if (get(x, y, z) == null) set(x, y, z, "air");
        }

        /** Air everywhere else above the foundation layer, then pane and fence connections. */
        void finish() {
            for (int x = 0; x < sx; x++) for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++)
                if (blocks[x][y][z] == null && y > 0) blocks[x][y][z] = "minecraft:air";
            for (int x = 0; x < sx; x++) for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) {
                String b = blocks[x][y][z];
                if (b == null) continue;
                String id = idOf(b);
                if (!(isPane(id) || isFence(id))) continue;
                StringBuilder sb = new StringBuilder(id).append('[');
                int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
                String[] names = {"north", "east", "south", "west"};
                for (int i = 0; i < 4; i++) {
                    String n = get(x + dirs[i][0], y, z + dirs[i][1]);
                    boolean c = n != null && connects(id, idOf(n));
                    if (i > 0) sb.append(',');
                    sb.append(names[i]).append('=').append(c);
                }
                blocks[x][y][z] = sb.append(']').toString();
            }
        }
    }

    /** Drops the save structure block, the ground under the build and entity data that must not be copied. */
    static void cleanHandBuilt(Grid g) {
        Set<String> ground = Set.of("minecraft:dirt", "minecraft:grass_block", "minecraft:coarse_dirt", "minecraft:smooth_stone",
                "minecraft:podzol", "minecraft:sand", "minecraft:snow_block", "minecraft:red_sand");
        for (int x = 0; x < g.sx; x++) for (int y = 0; y < g.sy; y++) for (int z = 0; z < g.sz; z++) {
            String b = g.get(x, y, z);
            if (b == null) continue;
            if (b.startsWith("minecraft:structure_block") && !b.contains("mode=data")) g.set(x, y, z, y == 0 ? null : "air");
            else if (y == 0 && ground.contains(idOf(b))) g.set(x, y, z, null);
        }
        for (Map<String, Object> e : g.entities) {
            @SuppressWarnings("unchecked") Map<String, Object> n = (Map<String, Object>) e.get("nbt");
            n.keySet().removeIf(k -> k.equals("UUID") || k.equals("Pos") || k.equals("Motion") || k.startsWith("Waystones"));
        }
    }

    static String idOf(String state) {
        int i = state.indexOf('[');
        return i < 0 ? state : state.substring(0, i);
    }

    static boolean isPane(String id) { return id.endsWith("glass_pane") || id.equals("minecraft:iron_bars"); }
    static boolean isFence(String id) { return id.endsWith("_fence"); }

    static boolean connects(String self, String other) {
        if (isPane(self) && isPane(other)) return true;
        if (isFence(self) && (isFence(other) || other.endsWith("_fence_gate"))) return true;
        return isFullBlock(other);
    }

    static final List<String> NOT_FULL = List.of("air", "stairs", "slab", "door", "torch", "lantern", "pane", "fence",
            "_wall", "ladder", "anvil", "grindstone", "lectern", "chest", "garrison_board", "jigsaw", "structure_block",
            "dirt_path", "pressure_plate", "carpet", "bed", "banner", "structure_void", "cobweb", "candle", "snow[",
            "minecraft:snow", "campfire");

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
            if (b.get("nbt") instanceof Map<?, ?> n) g.nbt.put(x + "," + y + "," + z, (Map<String, Object>) n);
        }
        for (Object o : (List<Object>) root.getOrDefault("entities", List.of())) g.entities.add((Map<String, Object>) o);
        return g;
    }

    /** Loot table per building type for its chests (src/main/resources/data/guardvillagersgarrison/loot_table/...). */
    static final Map<String, String> CHEST_LOOT = Map.of(
            "barracks", "guardvillagersgarrison:chests/village/barracks",
            "guard_tower", "guardvillagersgarrison:chests/village/guard_tower",
            "armoury", "guardvillagersgarrison:chests/village/armoury");

    /** Guards per building: one per marker. GuardSpawns turns each marker into one guard. */
    static final int MARKERS_PER_BUILDING = 2;

    /**
     * Every chest of the building gets the type's loot table (block entity tag LootTable), unless it already has a loot
     * table or items of its own (set in a hand build). Barrels stay empty decoration.
     */
    static void assignLoot(Grid g, String type) {
        String table = CHEST_LOOT.get(type);
        if (table == null) return;
        for (int x = 0; x < g.sx; x++) for (int y = 0; y < g.sy; y++) for (int z = 0; z < g.sz; z++) {
            String b = g.blocks[x][y][z];
            if (b == null || !idOf(b).equals("minecraft:chest")) continue;
            String key = x + "," + y + "," + z;
            Map<String, Object> old = g.nbt.get(key);
            if (old != null && (old.containsKey("LootTable") || (old.get("Items") instanceof List<?> items && !items.isEmpty()))) continue;
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("id", "minecraft:chest");
            t.put("LootTable", table);
            g.nbt.put(key, t);
        }
    }

    static void write(Style s, String type, Grid g, Set<String> used) throws IOException {
        g.finish();
        assignLoot(g, type);
        List<String> palette = new ArrayList<>();
        Map<String, Integer> index = new HashMap<>();
        List<Map<String, Object>> solid = new ArrayList<>(), rest = new ArrayList<>();
        int boards = 0, markers = 0, jigsaws = 0;
        for (int y = 0; y < g.sy; y++) for (int z = 0; z < g.sz; z++) for (int x = 0; x < g.sx; x++) {
            String state = g.blocks[x][y][z];
            if (state == null) continue; // left out = structure void: keeps the ground around the foundation
            int id = index.computeIfAbsent(state, k -> { palette.add(k); return palette.size() - 1; });
            used.add(state);
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("pos", List.of(x, y, z));
            b.put("state", id);
            Map<String, Object> extra = g.nbt.get(x + "," + y + "," + z);
            if (extra != null) b.put("nbt", extra);
            if (idOf(state).equals(BOARD)) boards++;
            if (idOf(state).equals("minecraft:jigsaw")) jigsaws++;
            if (extra != null && MARKER.equals(extra.get("metadata"))) markers++;
            // like vanilla: full blocks first, then blocks that hang on others
            (isFullBlock(idOf(state)) ? solid : rest).add(b);
        }
        if (markers != MARKERS_PER_BUILDING)
            throw new IllegalStateException(s.name() + " " + type + " has " + markers + " guard spawn markers, needs " + MARKERS_PER_BUILDING);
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

        Path file = OUT.resolve(s.name()).resolve(type + ".nbt");
        Files.createDirectories(file.getParent());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(file))))) {
            out.writeByte(10);
            out.writeUTF("");
            writePayload(out, root);
        }
        System.out.println("wrote " + file + " (" + g.sx + "x" + g.sy + "x" + g.sz + ", " + pal.size() + " states, "
                + jigsaws + " jigsaw, " + boards + " desk, " + markers + " markers, " + g.entities.size() + " entities)");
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

    static final Set<String> NON_VISUAL = Set.of("waterlogged", "powered", "occupied");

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
