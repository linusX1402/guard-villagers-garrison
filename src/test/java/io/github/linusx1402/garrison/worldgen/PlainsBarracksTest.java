package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The plains barracks template, its processor list barracks_plains and its shelf loot table (see tools/structures). */
class PlainsBarracksTest {
    private static final String NS = "guardvillagersgarrison";

    private record Block(int x, int y, int z, String id, CompoundTag state, CompoundTag nbt) {}

    private static List<Block> blocks;
    private static ListTag size;

    @BeforeAll
    static void load() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        CompoundTag root;
        try (InputStream in = PlainsBarracksTest.class.getResourceAsStream("/data/" + NS + "/structure/village/plains/barracks.nbt")) {
            assertNotNull(in);
            root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        }
        size = root.getListOrEmpty("size");
        blocks = new ArrayList<>();
        ListTag palette = root.getListOrEmpty("palette");
        for (CompoundTag b : root.getListOrEmpty("blocks").compoundStream().toList()) {
            CompoundTag state = palette.getCompoundOrEmpty(b.getIntOr("state", -1));
            ListTag pos = b.getListOrEmpty("pos");
            blocks.add(new Block(pos.getIntOr(0, -1), pos.getIntOr(1, -1), pos.getIntOr(2, -1), state.getStringOr("id", ""),
                    state.getCompoundOrEmpty("properties"), b.getCompoundOrEmpty("nbt")));
        }
    }

    private static JsonObject json(String path) throws IOException {
        try (InputStream in = PlainsBarracksTest.class.getResourceAsStream("/data/" + NS + "/" + path)) {
            assertNotNull(in, path);
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
    }

    private static List<JsonObject> rules() throws IOException {
        List<JsonObject> rules = new ArrayList<>();
        for (JsonElement processor : json("worldgen/processor_list/barracks_plains.json").getAsJsonArray("processors"))
            for (JsonElement rule : processor.getAsJsonObject().getAsJsonArray("rules")) rules.add(rule.getAsJsonObject());
        return rules;
    }

    private static List<Block> all(String id) {
        return blocks.stream().filter(b -> b.id().equals(id)).toList();
    }

    @Test
    void sizeEntrancesAndMarkers() {
        assertEquals(List.of(7, 11, 11), List.of(size.getIntOr(0, 0), size.getIntOr(1, 0), size.getIntOr(2, 0)));
        assertEquals(Set.of("west_up", "north_up", "east_up"),
                new TreeSet<>(all("minecraft:jigsaw").stream().map(b -> b.state().getStringOr("orientation", "")).toList()));
        assertEquals(3, all("minecraft:jigsaw").size());
        assertEquals(2, blocks.stream().filter(b -> b.id().equals("minecraft:structure_block")
                && b.nbt().getStringOr("metadata", "").equals(NS + ":guard_spawn")).count());
    }

    @Test
    void greenWoolIsTheOnlyGroundLayerAndNoGrassIsShipped() {
        List<Block> wool = all("minecraft:green_wool");
        assertEquals(18, wool.size());
        assertTrue(wool.stream().allMatch(b -> b.y() == 0));
        assertTrue(blocks.stream().noneMatch(b -> b.y() == 0 && !b.id().equals("minecraft:green_wool")
                && Set.of("minecraft:grass_block", "minecraft:dirt").contains(b.id())));
        assertTrue(all("minecraft:grass_block").isEmpty());
    }

    @Test
    void chestsAndChiseledBookshelvesCarryLootAndNoItems() {
        List<Block> chests = all("minecraft:chest");
        assertEquals(2, chests.size());
        for (Block b : chests) {
            assertEquals(NS + ":chests/village/plains/barracks", b.nbt().getStringOr("LootTable", ""), b.toString());
            assertFalse(b.nbt().contains("Items"), b.toString());
        }
        // the books come from BuildingDecorProcessor at placement, so the template shelves are empty
        List<Block> books = all("minecraft:chiseled_bookshelf");
        assertEquals(2, books.size());
        for (Block b : books) {
            assertFalse(b.nbt().contains("Items"), b.toString());
            for (int i = 0; i < 6; i++) assertEquals("false", b.state().getStringOr("slot_" + i + "_occupied", ""), b.toString());
        }
        assertEquals(Set.of("3,5,2", "3,5,8"), new TreeSet<>(chests.stream().map(b -> b.x() + "," + b.y() + "," + b.z()).toList()));
        assertEquals(Set.of("4,1,6", "4,3,6"), new TreeSet<>(books.stream().map(b -> b.x() + "," + b.y() + "," + b.z()).toList()));
    }

    @Test
    void threeShelvesOnTheGroundFloorAndThreeUpstairs() {
        List<Block> shelves = blocks.stream().filter(b -> b.id().equals("minecraft:oak_shelf")).toList();
        assertEquals(6, shelves.size());
        for (Block b : shelves) assertFalse(b.nbt().contains("Items"), b.toString());
        assertEquals(3, shelves.stream().filter(b -> b.y() < BuildingDecor.PLAINS_BARRACKS_UPPER_FLOOR_Y).count());
        assertEquals(3, shelves.stream().filter(b -> BuildingDecor.shelfStaysEmpty("plains", "barracks", b.y())).count());
    }

    @Test
    void theGameCanReadTheList() throws IOException {
        var ops = RegistryOps.create(JsonOps.INSTANCE, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        var list = StructureProcessorType.DIRECT_CODEC.parse(ops, json("worldgen/processor_list/barracks_plains.json")).getOrThrow();
        assertEquals(1, list.list().size());
    }

    private static String describe(String id, CompoundTag props) {
        return id + props.keySet().stream().map(k -> k + "=" + props.getStringOr(k, "")).sorted().toList();
    }

    @Test
    void everyCobblestoneWallStateHasAMossyRule() throws IOException {
        Set<String> inTemplate = new TreeSet<>();
        for (Block b : all("minecraft:cobblestone_wall")) inTemplate.add(describe(b.id(), b.state()));
        assertFalse(inTemplate.isEmpty());
        Set<String> ruled = new TreeSet<>();
        for (JsonObject rule : rules()) {
            JsonObject input = rule.getAsJsonObject("input_predicate");
            if (!input.get("predicate_type").getAsString().equals("minecraft:random_blockstate_match")) continue;
            assertEquals(0.1, input.get("probability").getAsDouble(), 1e-9);
            JsonObject in = input.getAsJsonObject("block_state"), out = rule.getAsJsonObject("output_state");
            assertEquals("minecraft:cobblestone_wall", in.get("id").getAsString());
            assertEquals("minecraft:mossy_cobblestone_wall", out.get("id").getAsString());
            assertEquals(in.get("properties"), out.get("properties"));
            ruled.add(in.get("id").getAsString() + in.getAsJsonObject("properties").asMap().entrySet().stream()
                    .map(e -> e.getKey() + "=" + e.getValue().getAsString()).sorted().toList());
        }
        assertEquals(inTemplate, ruled);
    }

    @Test
    void theRulesComeInOrderWithTheSpecChances() throws IOException {
        List<String> got = new ArrayList<>();
        for (JsonObject rule : rules()) {
            JsonObject input = rule.getAsJsonObject("input_predicate");
            if (input.get("predicate_type").getAsString().equals("minecraft:random_blockstate_match")) continue;
            assertEquals("minecraft:always_true", rule.getAsJsonObject("location_predicate").get("predicate_type").getAsString());
            JsonElement out = rule.get("output_state");
            got.add((input.get("block").getAsString() + " " + (input.has("probability") ? input.get("probability").getAsString() : "always") + " "
                    + (out.isJsonObject() ? out.getAsJsonObject().get("id").getAsString() : out.getAsString())).replace("minecraft:", ""));
        }
        assertEquals(List.of("cobblestone 0.1 mossy_cobblestone", "cobweb 0.5 air", "green_wool 0.4 cobblestone",
                "green_wool 0.6666667 dirt_path", "green_wool always grass_block"), got);
        // sequential shares of all wool: 40%, 60% * 2/3 = 40%, the rest 20%
        double first = 0.4, second = (1 - first) * 0.6666667, third = 1 - first - second;
        assertEquals(0.4, first, 1e-9);
        assertEquals(0.4, second, 1e-6);
        assertEquals(0.2, third, 1e-6);
        // one rule processor, so the first match wins and wool cobblestone is never mossified (the mossy rule comes before, on the template block)
        assertEquals(1, json("worldgen/processor_list/barracks_plains.json").getAsJsonArray("processors").size());
    }

    @Test
    void thePlainsPoolUsesTheList() throws IOException {
        Map<String, String> uses = new HashMap<>();
        for (JsonElement e : json("worldgen/template_pool/village/plains/garrison.json").getAsJsonArray("elements")) {
            JsonObject el = e.getAsJsonObject().getAsJsonObject("element");
            uses.put(el.get("location").getAsString(), el.get("processors").getAsString());
        }
        assertEquals(NS + ":barracks_plains", uses.get(NS + ":village/plains/barracks"));
        assertEquals(NS + ":barracks_plains", VillagePieces.processorsFor("plains", "barracks"));
        assertEquals(NS + ":armoury_plains", VillagePieces.processorsFor("plains", "armoury"));
        assertFalse(VillagePieces.processorsFor("desert", "barracks").equals(NS + ":barracks_plains"));
        assertFalse(VillagePieces.processorsFor("taiga", "barracks").equals(NS + ":barracks_plains"));
    }

    // ------------------------------------------------------------------ shelf table

    @Test
    void shelfTableGivesTwoThirdsOfAnItemPerShelfFromThreeKinds() throws IOException {
        JsonObject table = json("loot_table/shelves/village/barracks_plains.json");
        assertEquals(1, table.getAsJsonArray("pools").size());
        JsonObject pool = table.getAsJsonArray("pools").get(0).getAsJsonObject();
        assertEquals(3, pool.get("rolls").getAsInt());
        Map<String, Integer> weights = new HashMap<>();
        Map<String, Integer> potions = new HashMap<>();
        int total = 0, items = 0;
        for (JsonElement element : pool.getAsJsonArray("entries")) {
            JsonObject entry = element.getAsJsonObject();
            String type = entry.get("type").getAsString();
            int weight = entry.get("weight").getAsInt();
            total += weight;
            if (type.equals("minecraft:empty")) { weights.merge("empty", weight, Integer::sum); continue; }
            String name = entry.get("name").getAsString().replace("minecraft:", "");
            weights.merge(name, weight, Integer::sum);
            items += weight;
            assertFalse(entry.has("modifier") && entry.getAsJsonObject("modifier").has("count"), "all counts are 1: " + name);
            if (name.equals("potion"))
                potions.merge(entry.getAsJsonObject("modifier").get("id").getAsString().replace("minecraft:", ""), weight, Integer::sum);
        }
        assertEquals(Map.of("empty", 70, "bread", 10, "potion", 6, "golden_apple", 4), weights);
        assertEquals(Map.of("healing", 2, "swiftness", 2, "regeneration", 1, "strength", 1), potions);
        assertEquals(0.67, 3.0 * items / total, 0.01);
        // shares of the items: bread 50%, potions 30%, golden apple 20%
        assertEquals(0.5, 10.0 / items, 1e-9);
        assertEquals(0.3, 6.0 / items, 1e-9);
        assertEquals(0.2, 4.0 / items, 1e-9);
    }
}
