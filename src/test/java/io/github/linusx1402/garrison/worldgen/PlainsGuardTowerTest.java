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
import java.util.TreeMap;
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

/**
 * The second plains guard tower (guard_tower_2), its processor list guard_tower_2_plains, and the first one (guard_tower_1)
 * with the legacy guard_tower of version 0.1.0 (see tools/structures).
 */
class PlainsGuardTowerTest {
    private static final String NS = "guardvillagersgarrison";
    private static final double EPS = 1e-6;

    private record Block(int x, int y, int z, String id, CompoundTag state, CompoundTag nbt) {
        String key() { return x + "," + y + "," + z + " " + id + state + nbt; }
    }

    private record Template(ListTag size, List<Block> blocks, int entities, List<String> entityIds) {
        List<Block> all(String id) { return blocks.stream().filter(b -> b.id().equals(id)).toList(); }
    }

    private static Template two, one, legacy;

    @BeforeAll
    static void load() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        two = template("guard_tower_2");
        one = template("guard_tower_1");
        legacy = template("guard_tower");
    }

    private static Template template(String name) throws IOException {
        CompoundTag root;
        try (InputStream in = PlainsGuardTowerTest.class.getResourceAsStream("/data/" + NS + "/structure/village/plains/" + name + ".nbt")) {
            assertNotNull(in, name);
            root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        }
        List<Block> blocks = new ArrayList<>();
        ListTag palette = root.getListOrEmpty("palette");
        for (CompoundTag b : root.getListOrEmpty("blocks").compoundStream().toList()) {
            CompoundTag state = palette.getCompoundOrEmpty(b.getIntOr("state", -1));
            ListTag pos = b.getListOrEmpty("pos");
            blocks.add(new Block(pos.getIntOr(0, -1), pos.getIntOr(1, -1), pos.getIntOr(2, -1), state.getStringOr("id", ""),
                    state.getCompoundOrEmpty("properties"), b.getCompoundOrEmpty("nbt")));
        }
        List<String> entityIds = root.getListOrEmpty("entities").compoundStream()
                .map(e -> e.getCompoundOrEmpty("nbt").getStringOr("id", "")).toList();
        return new Template(root.getListOrEmpty("size"), blocks, entityIds.size(), entityIds);
    }

    private static JsonObject json(String path) throws IOException {
        try (InputStream in = PlainsGuardTowerTest.class.getResourceAsStream("/data/" + NS + "/" + path)) {
            assertNotNull(in, path);
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
    }

    private static List<JsonObject> rules() throws IOException {
        List<JsonObject> rules = new ArrayList<>();
        for (JsonElement processor : json("worldgen/processor_list/guard_tower_2_plains.json").getAsJsonArray("processors"))
            for (JsonElement rule : processor.getAsJsonObject().getAsJsonArray("rules")) rules.add(rule.getAsJsonObject());
        return rules;
    }

    private static String describe(String id, CompoundTag props) {
        return id + props.keySet().stream().map(k -> k + "=" + props.getStringOr(k, "")).sorted().toList();
    }

    private static String describe(JsonObject state) {
        return state.get("id").getAsString() + state.getAsJsonObject("properties").asMap().entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue().getAsString()).sorted().toList();
    }

    private static String idOf(JsonElement output) {
        return (output.isJsonObject() ? output.getAsJsonObject().get("id").getAsString() : output.getAsString()).replace("minecraft:", "");
    }

    /**
     * The share of every output a block (or block state) turns into, from the rules in order, first match wins: a rule with
     * probability p takes p of what is left. {@code key} is the block id, or the described state for state rules.
     */
    private static Map<String, Double> shares(String key, boolean state) throws IOException {
        Map<String, Double> out = new TreeMap<>();
        double left = 1;
        for (JsonObject rule : rules()) {
            JsonObject input = rule.getAsJsonObject("input_predicate");
            boolean stateRule = input.get("predicate_type").getAsString().equals("minecraft:random_blockstate_match");
            if (stateRule != state) continue;
            String ruleKey = stateRule ? describe(input.getAsJsonObject("block_state")) : input.get("block").getAsString();
            if (!ruleKey.equals(key)) continue;
            double p = input.has("probability") ? input.get("probability").getAsDouble() : 1;
            out.merge(idOf(rule.get("output_state")), left * p, Double::sum);
            left *= 1 - p;
        }
        if (left > EPS) out.put("(stays)", left);
        return out;
    }

    // ------------------------------------------------------------------ templates

    @Test
    void sizeEntranceAndMarkers() {
        assertEquals(List.of(11, 14, 11), List.of(two.size().getIntOr(0, 0), two.size().getIntOr(1, 0), two.size().getIntOr(2, 0)));
        List<Block> jigsaws = two.all("minecraft:jigsaw");
        assertEquals(1, jigsaws.size());
        assertEquals("west_up", jigsaws.get(0).state().getStringOr("orientation", ""));
        assertEquals("0,1,5", jigsaws.get(0).x() + "," + jigsaws.get(0).y() + "," + jigsaws.get(0).z());
        List<Block> markers = two.blocks().stream().filter(b -> b.id().equals("minecraft:structure_block")
                && b.nbt().getStringOr("metadata", "").equals(NS + ":guard_spawn")).toList();
        assertEquals(Set.of("3,1,5", "5,12,5"), new TreeSet<>(markers.stream().map(b -> b.x() + "," + b.y() + "," + b.z()).toList()));
    }

    @Test
    void greenWoolIsKeptForTheProcessorList() {
        assertEquals(20, two.all("minecraft:green_wool").size());
        assertTrue(two.all("minecraft:grass_block").isEmpty());
    }

    @Test
    void lootTablesStatedInTheTemplate() {
        for (Block b : two.all("minecraft:chest")) {
            assertEquals(NS + ":chests/village/plains/guard_tower", b.nbt().getStringOr("LootTable", ""), b.toString());
            assertFalse(b.nbt().contains("Items"), b.toString());
        }
        assertFalse(two.all("minecraft:chest").isEmpty());
        for (Block b : two.all("minecraft:barrel")) {
            assertEquals(NS + ":barrels/village/plains/guard_tower", b.nbt().getStringOr("LootTable", ""), b.toString());
            assertFalse(b.nbt().contains("Items"), b.toString());
        }
        assertFalse(two.all("minecraft:barrel").isEmpty());
        for (Block b : two.all("minecraft:decorated_pot")) {
            assertEquals(NS + ":pots/village/decorated_pot", b.nbt().getStringOr("LootTable", ""), b.toString());
        }
        assertFalse(two.all("minecraft:decorated_pot").isEmpty());
        for (String table : List.of("chests/village/plains/guard_tower", "barrels/village/plains/guard_tower",
                "pots/village/decorated_pot", "shelves/village/guard_tower"))
            assertNotNull(PlainsGuardTowerTest.class.getResource("/data/" + NS + "/loot_table/" + table + ".json"), table);
    }

    @Test
    void threeArmourStandsAndFourShelves() {
        assertEquals(List.of("minecraft:armor_stand", "minecraft:armor_stand", "minecraft:armor_stand"), two.entityIds());
        List<Block> shelves = two.all("minecraft:oak_shelf");
        assertEquals(4, shelves.size());
        for (Block b : shelves) assertFalse(b.nbt().contains("Items"), b.toString());
        // the shelf loot of a tower comes from its type, whatever the variant
        assertEquals("guard_tower", BuildingDecor.shelfKind("plains", "guard_tower"));
        assertTrue(BuildingDecor.building(NS, NS, "village/plains/guard_tower_2").isPresent());
        assertEquals("guard_tower", BuildingDecor.building(NS, NS, "village/plains/guard_tower_2").get().type());
    }

    @Test
    void towerOneAndTheLegacyTemplateHaveTheSameBlocks() {
        assertEquals(legacy.size(), one.size());
        assertEquals(legacy.blocks().stream().map(Block::key).sorted().toList(), one.blocks().stream().map(Block::key).sorted().toList());
        assertEquals(legacy.entityIds(), one.entityIds());
        assertFalse(legacy.blocks().isEmpty());
    }

    // ------------------------------------------------------------------ processor list

    @Test
    void theGameCanReadTheList() throws IOException {
        var ops = RegistryOps.create(JsonOps.INSTANCE, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        var list = StructureProcessorType.DIRECT_CODEC.parse(ops, json("worldgen/processor_list/guard_tower_2_plains.json")).getOrThrow();
        assertEquals(1, list.list().size()); // one rule processor: the first matching rule wins
    }

    @Test
    void cobblestoneShares() throws IOException {
        Map<String, Double> s = shares("minecraft:cobblestone", false);
        assertEquals(Set.of("stone_bricks", "cracked_stone_bricks", "andesite", "(stays)"), s.keySet());
        assertEquals(0.30, s.get("stone_bricks"), EPS);
        assertEquals(0.05, s.get("cracked_stone_bricks"), EPS);
        assertEquals(0.15, s.get("andesite"), EPS);
        assertEquals(0.50, s.get("(stays)"), EPS);
    }

    @Test
    void everyStairsAndWallStateHasARulePairWithTheSameProperties() throws IOException {
        Map<String, String[]> kinds = Map.of("minecraft:cobblestone_stairs", new String[]{"stone_brick_stairs", "andesite_stairs"},
                "minecraft:cobblestone_wall", new String[]{"stone_brick_wall", "andesite_wall"});
        for (var kind : kinds.entrySet()) {
            Set<String> inTemplate = new TreeSet<>();
            for (Block b : two.all(kind.getKey())) inTemplate.add(describe(b.id(), b.state()));
            assertFalse(inTemplate.isEmpty(), kind.getKey());
            Set<String> ruled = new TreeSet<>();
            for (JsonObject rule : rules()) {
                JsonObject input = rule.getAsJsonObject("input_predicate");
                if (!input.get("predicate_type").getAsString().equals("minecraft:random_blockstate_match")) continue;
                JsonObject in = input.getAsJsonObject("block_state");
                if (!in.get("id").getAsString().equals(kind.getKey())) continue;
                JsonObject out = rule.getAsJsonObject("output_state");
                assertEquals(in.get("properties"), out.get("properties"), describe(in));
                assertTrue(Set.of("minecraft:" + kind.getValue()[0], "minecraft:" + kind.getValue()[1]).contains(out.get("id").getAsString()));
                ruled.add(describe(in));
            }
            assertEquals(inTemplate, ruled);
            for (String state : inTemplate) {
                Map<String, Double> s = shares(state, true);
                assertEquals(Set.of(kind.getValue()[0], kind.getValue()[1], "(stays)"), s.keySet(), state);
                assertEquals(0.35, s.get(kind.getValue()[0]), EPS, state);
                assertEquals(0.15, s.get(kind.getValue()[1]), EPS, state);
                assertEquals(0.50, s.get("(stays)"), EPS, state);
            }
        }
    }

    @Test
    void mushroomsAndWool() throws IOException {
        Map<String, Double> mushroom = shares("minecraft:shelf_mushroom", false);
        assertEquals(0.75, mushroom.get("air"), EPS);
        assertEquals(0.25, mushroom.get("(stays)"), EPS);
        Map<String, Double> wool = shares("minecraft:green_wool", false);
        assertEquals(Set.of("coarse_dirt", "grass_block"), wool.keySet()); // nothing stays
        assertEquals(0.3, wool.get("coarse_dirt"), EPS);
        assertEquals(0.7, wool.get("grass_block"), EPS);
        // cobwebs and moss are not touched
        assertTrue(shares("minecraft:cobweb", false).get("(stays)") > 0.99);
        assertTrue(rules().stream().noneMatch(r -> idOf(r.get("output_state")).contains("mossy")));
    }

    @Test
    void thePoolUsesTheListsPerVariant() throws IOException {
        Map<String, String> uses = new HashMap<>();
        for (JsonElement e : json("worldgen/template_pool/village/plains/garrison.json").getAsJsonArray("elements")) {
            JsonObject el = e.getAsJsonObject().getAsJsonObject("element");
            uses.put(el.get("location").getAsString(), el.get("processors").getAsString());
        }
        assertEquals(NS + ":guard_tower_2_plains", uses.get(NS + ":village/plains/guard_tower_2"));
        assertEquals("minecraft:mossify_10_percent", uses.get(NS + ":village/plains/guard_tower_1"));
        assertFalse(uses.containsKey(NS + ":village/plains/guard_tower"), "the legacy template is in no pool");
        assertEquals(NS + ":guard_tower_2_plains", VillagePieces.processorsFor("plains", "guard_tower_2"));
        assertEquals("minecraft:mossify_10_percent", VillagePieces.processorsFor("plains", "guard_tower_1"));
        assertEquals("minecraft:mossify_10_percent", VillagePieces.processorsFor("plains", "guard_tower"));
        assertEquals(NS + ":barracks_plains", VillagePieces.processorsFor("plains", "barracks"));
        assertFalse(VillagePieces.processorsFor("desert", "guard_tower_2").equals(NS + ":guard_tower_2_plains"));
    }
}
