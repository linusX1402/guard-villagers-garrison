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
import java.util.HashSet;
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

/** The plains armoury template and its processor list armoury_plains (the redesigned building, see tools/structures). */
class PlainsArmouryTest {
    private static final String NS = "guardvillagersgarrison";

    private record Block(String id, CompoundTag state, CompoundTag nbt) {}

    private static List<Block> blocks;

    @BeforeAll
    static void load() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        CompoundTag root;
        try (InputStream in = PlainsArmouryTest.class.getResourceAsStream("/data/" + NS + "/structure/village/plains/armoury.nbt")) {
            assertNotNull(in);
            root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        }
        blocks = new ArrayList<>();
        ListTag palette = root.getListOrEmpty("palette");
        for (CompoundTag b : root.getListOrEmpty("blocks").compoundStream().toList()) {
            CompoundTag state = palette.getCompoundOrEmpty(b.getIntOr("state", -1));
            blocks.add(new Block(state.getStringOr("id", ""), state.getCompoundOrEmpty("properties"), b.getCompoundOrEmpty("nbt")));
        }
    }

    private static JsonObject processorList() throws IOException {
        try (InputStream in = PlainsArmouryTest.class.getResourceAsStream("/data/" + NS + "/worldgen/processor_list/armoury_plains.json")) {
            assertNotNull(in);
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
    }

    private static List<JsonObject> rules() throws IOException {
        List<JsonObject> rules = new ArrayList<>();
        for (JsonElement processor : processorList().getAsJsonArray("processors"))
            for (JsonElement rule : processor.getAsJsonObject().getAsJsonArray("rules")) rules.add(rule.getAsJsonObject());
        return rules;
    }

    @Test
    void hasThreeGuardMarkersAndNoBoardOrWorkstations() {
        long markers = blocks.stream().filter(b -> b.id().equals("minecraft:structure_block")
                && b.nbt().getStringOr("metadata", "").equals(NS + ":guard_spawn")).count();
        assertEquals(3, markers);
        for (Block b : blocks)
            assertFalse(Set.of(NS + ":garrison_board", "minecraft:crafting_table", "minecraft:smithing_table").contains(b.id()), b.id());
    }

    @Test
    void containersHaveLootTablesAndNoItems() {
        Set<String> tables = new HashSet<>();
        for (Block b : blocks) {
            if (!Set.of("minecraft:barrel", "minecraft:chest", "minecraft:trapped_chest", "minecraft:decorated_pot").contains(b.id())) continue;
            assertFalse(b.nbt().contains("Items") || b.nbt().contains("item"), "items in " + b);
            tables.add(b.nbt().getStringOr("LootTable", ""));
        }
        assertEquals(Set.of(NS + ":barrels/village/plains/armoury", NS + ":chests/village/plains/armoury", NS + ":pots/village/decorated_pot"), tables);
    }

    @Test
    void noGroundIsShippedButTheEntranceMarkerAndTheAndesite() {
        // layer y=0 is not stored for dropped ground; the strip in front of the west entrances is lime_wool
        long wool = blocks.stream().filter(b -> b.id().equals("minecraft:lime_wool")).count();
        assertEquals(14, wool);
        assertFalse(blocks.stream().anyMatch(b -> Set.of("minecraft:grass_block", "minecraft:dirt").contains(b.id())));
        assertEquals(13, blocks.stream().filter(b -> b.id().equals("minecraft:andesite")).count());
    }

    @Test
    void theGameCanReadTheList() throws IOException {
        var ops = RegistryOps.create(JsonOps.INSTANCE, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        var list = StructureProcessorType.DIRECT_CODEC.parse(ops, processorList()).getOrThrow();
        assertEquals(1, list.list().size());
    }

    @Test
    void everyCobblestoneStairAndSlabStateHasAMossyRule() throws IOException {
        Set<String> inTemplate = new TreeSet<>();
        for (Block b : blocks)
            if (b.id().equals("minecraft:cobblestone_stairs") || b.id().equals("minecraft:cobblestone_slab")) inTemplate.add(describe(b.id(), b.state()));
        assertFalse(inTemplate.isEmpty());
        Set<String> ruled = new TreeSet<>();
        for (JsonObject rule : rules()) {
            JsonObject input = rule.getAsJsonObject("input_predicate");
            if (!input.get("predicate_type").getAsString().equals("minecraft:random_blockstate_match")) continue;
            assertEquals(0.1, input.get("probability").getAsDouble(), 1e-9);
            JsonObject in = input.getAsJsonObject("block_state"), out = rule.getAsJsonObject("output_state");
            assertEquals(in.get("id").getAsString().replace("cobblestone", "mossy_cobblestone"), out.get("id").getAsString());
            assertEquals(in.get("properties"), out.get("properties"));
            ruled.add(in.get("id").getAsString() + in.getAsJsonObject("properties").asMap().entrySet().stream()
                    .map(e -> e.getKey() + "=" + e.getValue().getAsString()).sorted().toList());
        }
        assertEquals(inTemplate, ruled);
    }

    private static String describe(String id, CompoundTag props) {
        return id + props.keySet().stream().map(k -> k + "=" + props.getStringOr(k, "")).sorted().toList();
    }

    @Test
    void theRulesHaveTheSpecChances() throws IOException {
        List<String> got = new ArrayList<>();
        for (JsonObject rule : rules()) {
            JsonObject input = rule.getAsJsonObject("input_predicate");
            if (input.get("predicate_type").getAsString().equals("minecraft:random_blockstate_match")) continue;
            assertEquals("minecraft:always_true", rule.getAsJsonObject("location_predicate").get("predicate_type").getAsString());
            JsonElement out = rule.get("output_state");
            got.add((input.get("block").getAsString() + " " + (input.has("probability") ? input.get("probability").getAsString() : "always") + " "
                    + (out.isJsonObject() ? out.getAsJsonObject().get("id").getAsString() : out.getAsString())).replace("minecraft:", ""));
        }
        assertEquals(List.of("cobblestone 0.1 mossy_cobblestone", "andesite 0.4 gravel", "cobweb 0.5 air",
                "lime_wool 0.3 dirt_path", "lime_wool always grass_block"), got);
    }

    @Test
    void thePlainsPoolUsesTheList() throws IOException {
        try (InputStream in = PlainsArmouryTest.class.getResourceAsStream("/data/" + NS + "/worldgen/template_pool/village/plains/garrison.json")) {
            assertNotNull(in);
            JsonObject pool = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, String> uses = new java.util.HashMap<>();
            for (JsonElement e : pool.getAsJsonArray("elements")) {
                JsonObject el = e.getAsJsonObject().getAsJsonObject("element");
                uses.put(el.get("location").getAsString(), el.get("processors").getAsString());
            }
            assertEquals(NS + ":armoury_plains", uses.get(NS + ":village/plains/armoury"));
        }
        assertEquals(NS + ":armoury_plains", VillagePieces.processorsFor("plains", "armoury"));
        assertTrue(!VillagePieces.processorsFor("desert", "armoury").equals(NS + ":armoury_plains"));
    }
}
