/*
 * Generates the container loot tables of the garrison buildings (Guard Villagers: Garrison).
 *
 * Run from the repository root (plain JDK 25, no build, no dependencies):
 *
 *     java tools/loot/GenLootTables.java [output root]
 *
 * It writes into src/main/resources/data/guardvillagersgarrison/loot_table/ (or the output root given as the first
 * argument) and is idempotent: running it on the committed files changes nothing, byte for byte (it writes LF line
 * endings; a Windows checkout with core.autocrlf shows CRLF in the working tree, git compares the LF blobs). It only
 * writes the files listed below; it never deletes or touches any other file. The enchanted-book pools (BOOK_CHANCE and
 * the book entries of the decorated pot and the cellar barrels) are part of its output:
 *
 *   barrels/village/{barracks_loft,barracks,guard_tower,armoury}.json   base tables of the barrels
 *   barrels/village/barracks_loft_snowy.json                            snowy loft barrel: fish instead of crops
 *   barrels/village/desert/armoury_cellar.json                          barrels of the desert armoury cellar
 *   village/tipped_arrows/<style>.json                                  tipped arrows per village style
 *   village/snowy_extras.json                                           ice balls and snowballs for the snowy style
 *   barrels/village/{plains,desert}/{stable,stable_loft}.json          barrels of the stables (no wrappers)
 *   chests/village/desert/{stable,stable_fletcher}.json                 back (camel gear) and front chest of the desert stable
 *   pots/village/decorated_pot.json                                     decorated pots of every building
 *   chests/village/<style>/<type>.json                                  wrappers: base table + arrows (+ snowy extras)
 *   barrels/village/<style>/<kind>.json                                 wrappers, same
 *
 * The book pool of the chests and the armoury barrel lives only in the wrappers (one roll per container), never in the
 * base tables they nest. The chest base tables chests/village/{barracks,guard_tower,armoury}.json and the stable chest table
 * chests/village/plains/stable.json are written by hand and not touched here.
 * Shelf, chiseled bookshelf and armour stand tables are not generated here either.
 *
 * The chances at which the addons are appended live in ARROW_CHANCE and SNOWY_EXTRAS_CHANCE below. No table of this
 * mod may contain torches (GameTests check this).
 *
 * GenStructures (tools/structures) points the chests and barrels of the 15 templates at the wrapper ids written here.
 */

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class GenLootTables {
    static final String NS = "guardvillagersgarrison";
    static Path ROOT = Path.of("src/main/resources/data/" + NS + "/loot_table");
    static final List<String> STYLES = List.of("plains", "desert", "savanna", "taiga", "snowy");

    /** Percent chance that a container gets the tipped arrows of its style. 0 = the wrapper has no arrow pool. */
    static final Map<String, Integer> ARROW_CHANCE = new LinkedHashMap<>();
    static {
        ARROW_CHANCE.put("chests/barracks", 40);
        ARROW_CHANCE.put("chests/guard_tower", 40);
        ARROW_CHANCE.put("chests/armoury", 40);
        ARROW_CHANCE.put("barrels/barracks_loft", 0);
        ARROW_CHANCE.put("barrels/barracks", 0);
        ARROW_CHANCE.put("barrels/guard_tower", 20);
        ARROW_CHANCE.put("barrels/armoury", 20);
    }
    /** Percent chance that any container of a snowy building also gets the snowy extras. */
    static final int SNOWY_EXTRAS_CHANCE = 35;

    /** Chance of one random garrison enchanted book, as an extra pool. Kinds not listed have none. */
    static final Map<String, String> BOOK_CHANCE = Map.of("chests/barracks", "0.05", "chests/armoury", "0.1", "barrels/armoury", "0.05");

    public static void main(String[] args) throws IOException {
        if (args.length > 0) ROOT = Path.of(args[0]);
        int n = 0;
        // ---- base tables of the barrels
        write("barrels/village/barracks_loft", barracksLoft(
                item("potato", 6, 1, 4), item("poisonous_potato", 5, 1, 3), item("carrot", 4, 1, 3)));
        // snowy villages store fish instead of crops
        write("barrels/village/barracks_loft_snowy", barracksLoft(
                item("cod", 4, 1, 3), item("salmon", 3, 1, 3), item("cooked_cod", 5, 1, 3), item("cooked_salmon", 3, 1, 2)));
        write("barrels/village/barracks", table(
                pool(uniform(1, 3),
                        item("bread", 6, 1, 3), item("coal", 5, 1, 4), item("leather", 4, 1, 2), item("arrow", 4, 2, 6),
                        item("iron_nugget", 3, 1, 4), item("string", 3, 1, 3), empty(4))));
        write("barrels/village/guard_tower", table(
                pool(uniform(1, 3),
                        item("arrow", 8, 2, 8), item("flint", 5, 1, 3), item("feather", 5, 1, 4), item("stick", 4, 2, 6),
                        item("string", 4, 1, 3), item("bread", 4, 1, 2),
                        item("spyglass", 1, 1, 1), empty(4))));
        write("barrels/village/armoury", table(
                pool(uniform(1, 3),
                        item("iron_nugget", 8, 2, 6), item("coal", 6, 1, 4), item("flint", 4, 1, 3), item("stick", 4, 2, 6),
                        item("leather", 4, 1, 2), item("feather", 3, 1, 3), item("iron_ingot", 2, 1, 2),
                        item("copper_ingot", 3, 1, 3), empty(4))));
        n += 5;

        // ---- tipped arrows per style: vanilla shooters where they exist (Stray: slowness, Parched: weakness), else proposals
        write("village/tipped_arrows/plains", arrows(arrow("slowness", 4), arrow("poison", 4)));
        write("village/tipped_arrows/desert", arrows(arrow("weakness", 1)));
        write("village/tipped_arrows/savanna", arrows(arrow("weakness", 6), arrow("harming", 2)));
        write("village/tipped_arrows/taiga", arrows(arrow("slowness", 6), arrow("poison", 2)));
        write("village/tipped_arrows/snowy", arrows(arrow("slowness", 1)));
        n += 5;

        // ---- snowy extras (ice_ball is new in 26.4, stacks to 16)
        write("village/snowy_extras", table(
                pool("1", item("ice_ball", 5, 1, 4), item("snowball", 3, 2, 8), item("ice", 1, 1, 2))));
        n++;

        // ---- decorated pots of every building: 6% enchanted book, 8% splash potion, 12% emeralds,
        //      8% gold nuggets, 5% iron ingots, 3% gold ingot, 38% clutter, 20% nothing
        write("pots/village/decorated_pot", table(pool("1",
                enchantedBook(24), splash("strength", 16), splash("swiftness", 16),
                item("string", 19, 1, 3), item("wheat_seeds", 19, 1, 4), item("flint", 19, 1, 2), item("stick", 19, 1, 4),
                item("feather", 19, 1, 3), item("bone", 19, 1, 2), item("clay_ball", 19, 1, 3), item("iron_nugget", 19, 1, 3),
                item("emerald", 48, 1, 4), item("gold_nugget", 32, 2, 6), item("iron_ingot", 20, 1, 2),
                item("gold_ingot", 12, 1, 1), empty(80))));
        n++;

        // ---- barrels of the cellar under the desert armoury: mostly junk, sometimes something worth the climb
        write("barrels/village/desert/armoury_cellar", table(
                pool(uniform(2, 5),
                        item("stick", 6, 1, 5), item("string", 6, 1, 4), item("bone", 6, 1, 3), item("rotten_flesh", 6, 1, 4),
                        item("flint", 5, 1, 3), item("feather", 5, 1, 3), item("glass_bottle", 5, 1, 2), item("paper", 4, 1, 3),
                        item("clay_ball", 4, 1, 4), item("dead_bush", 3, 1, 1), item("spider_eye", 3, 1, 2),
                        item("gunpowder", 3, 1, 3), item("iron_nugget", 4, 1, 5), empty(10)),
                pool("1",
                        ominousBottle(5), item("experience_bottle", 10, 1, 4), enchantedBook(6), item("emerald", 15, 1, 4),
                        potion("strength", 3), potion("weakness", 3), potion("swiftness", 3), potion("regeneration", 3),
                        splash("strength", 3), splash("weakness", 3), splash("swiftness", 3), splash("regeneration", 3), empty(40))));
        n++;

        // ---- wrappers
        for (String style : STYLES) {
            for (Map.Entry<String, Integer> e : ARROW_CHANCE.entrySet()) {
                String kind = e.getKey().substring(e.getKey().indexOf('/') + 1);
                boolean chest = e.getKey().startsWith("chests/");
                String base = (chest ? "chests/village/" : "barrels/village/") + kind;
                if (style.equals("snowy") && kind.equals("barracks_loft")) base += "_snowy";
                List<String> pools = new ArrayList<>();
                pools.add(pool("1", ref(NS + ":" + base, null)));
                if (e.getValue() > 0)
                    pools.add(pool("1", ref(NS + ":village/tipped_arrows/" + style, e.getValue()), empty(100 - e.getValue())));
                if (style.equals("snowy"))
                    pools.add(pool("1", ref(NS + ":village/snowy_extras", SNOWY_EXTRAS_CHANCE), empty(100 - SNOWY_EXTRAS_CHANCE)));
                if (BOOK_CHANCE.containsKey(e.getKey())) pools.add(bookPool(BOOK_CHANCE.get(e.getKey())));
                write((chest ? "chests/village/" : "barrels/village/") + style + "/" + kind, table(pools.toArray(String[]::new)));
                n++;
            }
        }
        // ---- stables: ground floor barrels (no food), loft barrels. The desert barrel holds the same as the plains one
        for (String style : List.of("plains", "desert")) {
            write("barrels/village/" + style + "/stable", table(
                    pool(uniform(1, 2),
                            item("iron_nugget", 8, 2, 5), item("coal", 6, 1, 3), item("charcoal", 6, 1, 3), item("raw_iron", 4, 1, 2),
                            item("flint", 3, 1, 2), item("stick", 3, 2, 4), item("iron_ingot", 2, 1, 1), item("iron_chain", 2, 1, 1),
                            empty(6))));
            String loft = NS + ":barrels/village/" + style + "/";
            write("barrels/village/" + style + "/stable_loft", table(
                    pool("1", ref(loft + "barracks_loft", 1), ref(loft + "guard_tower", 1), ref(loft + "armoury", 1))));
            n += 2;
        }

        // ---- desert stable chests: camel gear in the back (no horse armour), fletcher goods in the front
        write("chests/village/desert/stable", table(
                chancePool("0.25", item("saddle", 1, 1, 1)),
                pool(uniform(2, 4),
                        item("cactus", 10, 1, 3), item("lead", 4, 1, 1), item("leather", 8, 1, 3), item("string", 8, 1, 3),
                        item("brown_wool", 3, 1, 2), item("white_wool", 3, 1, 2), item("brown_carpet", 3, 1, 2),
                        item("white_carpet", 3, 1, 2), item("emerald", 1, 1, 1), item("name_tag", 1, 1, 1))));
        write("chests/village/desert/stable_fletcher", table(
                pool(uniform(2, 5),
                        item("arrow", 10, 4, 12), item("flint", 6, 1, 4), item("feather", 6, 1, 4), item("stick", 6, 2, 6),
                        item("string", 5, 1, 3)),
                chancePool("0.2", item("bow", 1, 1, 1)),
                chancePool("0.2", item("crossbow", 1, 1, 1)),
                pool("1", ref(NS + ":village/tipped_arrows/desert", ARROW_CHANCE.get("chests/guard_tower")),
                        empty(100 - ARROW_CHANCE.get("chests/guard_tower")))));
        n += 2;

        System.out.println("wrote " + n + " loot tables under " + ROOT);
    }

    // ------------------------------------------------------------------ building blocks

    /** The barracks loft barrel: shared stock plus the food entries of its style. */
    static String barracksLoft(String... food) {
        List<String> entries = new ArrayList<>(List.of(
                item("wheat", 10, 2, 8), item("bread", 10, 1, 3), item("string", 8, 1, 4)));
        entries.addAll(List.of(food));
        entries.addAll(List.of(item("leather", 3, 1, 2), item("white_wool", 3, 1, 2), item("candle", 1, 1, 1)));
        return table(pool(uniform(2, 5), entries.toArray(String[]::new)));
    }

    static String table(String... pools) {
        return "{\n  \"type\": \"minecraft:chest\",\n  \"pools\": [\n" + String.join(",\n", pools) + "\n  ]\n}\n";
    }

    static String pool(String rolls, String... entries) {
        return "    {\n      \"rolls\": " + rolls + ",\n      \"entries\": [\n        " + String.join(",\n        ", entries)
                + "\n      ]\n    }";
    }

    /** A pool of one roll that is only used with the given chance. */
    static String chancePool(String chance, String entry) {
        return "    {\n      \"rolls\": 1,\n      \"condition\": { \"type\": \"minecraft:random_chance\", \"chance\": " + chance
                + " },\n      \"entries\": [\n        " + entry + "\n      ]\n    }";
    }

    /** A pool that holds one random garrison enchanted book, with the given chance. */
    static String bookPool(String chance) {
        return chancePool(chance, enchantedBook(null));
    }

    static String enchantedBook(Integer weight) {
        return "{ \"type\": \"minecraft:item\", \"name\": \"minecraft:book\"" + (weight == null ? "" : ", \"weight\": " + weight)
                + ",\n          \"modifier\": { \"type\": \"minecraft:enchant_randomly\", \"options\": \"#" + NS + ":garrison\" } }";
    }

    static String splash(String potion, int weight) {
        return potionItem("splash_potion", potion, weight);
    }

    static String uniform(int min, int max) {
        return "{ \"type\": \"minecraft:uniform\", \"min\": " + min + ", \"max\": " + max + " }";
    }

    /** An item entry; a count range is only written when it is not exactly 1. */
    static String item(String id, int weight, int min, int max) {
        String s = "{ \"type\": \"minecraft:item\", \"name\": \"minecraft:" + id + "\", \"weight\": " + weight;
        if (min != 1 || max != 1) {
            s += ",\n          \"modifier\": { \"type\": \"minecraft:set_count\", \"count\": "
                    + (min == max ? String.valueOf(min) : uniform(min, max)) + " } }";
        } else s += " }";
        return s;
    }

    static String empty(int weight) {
        return "{ \"type\": \"minecraft:empty\", \"weight\": " + weight + " }";
    }

    /** A nested loot table entry, with a weight if given. */
    static String ref(String id, Integer weight) {
        return "{ \"type\": \"minecraft:loot_table\", \"value\": \"" + id + "\"" + (weight == null ? "" : ", \"weight\": " + weight) + " }";
    }

    static String potion(String potion, int weight) {
        return potionItem("potion", potion, weight);
    }

    /** Bad Omen I to III. */
    static String ominousBottle(int weight) {
        return "{ \"type\": \"minecraft:item\", \"name\": \"minecraft:ominous_bottle\", \"weight\": " + weight
                + ",\n          \"modifier\": { \"type\": \"minecraft:set_ominous_bottle_amplifier\", \"amplifier\": " + uniform(0, 2) + " } }";
    }

    private static String potionItem(String item, String potion, int weight) {
        return "{ \"type\": \"minecraft:item\", \"name\": \"minecraft:" + item + "\", \"weight\": " + weight
                + ",\n          \"modifier\": { \"type\": \"minecraft:set_potion\", \"id\": \"minecraft:" + potion + "\" } }";
    }

    static String arrow(String potion, int weight) {
        return "{ \"type\": \"minecraft:item\", \"name\": \"minecraft:tipped_arrow\", \"weight\": " + weight
                + ",\n          \"modifier\": [\n            { \"type\": \"minecraft:set_potion\", \"id\": \"minecraft:" + potion + "\" },\n"
                + "            { \"type\": \"minecraft:set_count\", \"count\": " + uniform(2, 6) + " }\n          ] }";
    }

    static String arrows(String... entries) {
        return table(pool("1", entries));
    }

    static void write(String id, String json) throws IOException {
        Path file = ROOT.resolve(id + ".json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, json);
    }
}
