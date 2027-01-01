package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The savanna barracks barracks_1 (9x8x13, on stilts) and the legacy savanna/barracks template of version 0.1.0 (see tools/structures). */
class SavannaBarracksTest {
    private static final String NS = "guardvillagersgarrison";

    private record Block(int x, int y, int z, String id, CompoundTag state, CompoundTag nbt) {}

    private record Template(ListTag size, List<Block> blocks) {
        List<Block> all(String id) { return blocks.stream().filter(b -> b.id().equals(id)).toList(); }
    }

    private static Template one, legacy;

    @BeforeAll
    static void load() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        one = template("barracks_1");
        legacy = template("barracks");
    }

    private static Template template(String name) throws IOException {
        CompoundTag root;
        try (InputStream in = SavannaBarracksTest.class.getResourceAsStream("/data/" + NS + "/structure/village/savanna/" + name + ".nbt")) {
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
        return new Template(root.getListOrEmpty("size"), blocks);
    }

    private static List<Integer> size(Template t) {
        return List.of(t.size().getIntOr(0, 0), t.size().getIntOr(1, 0), t.size().getIntOr(2, 0));
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = SavannaBarracksTest.class.getResourceAsStream("/data/" + NS + "/" + path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void sizeEntranceAndMarkers() {
        assertEquals(List.of(9, 8, 13), size(one));
        List<Block> jigsaws = one.all("minecraft:jigsaw");
        assertEquals(1, jigsaws.size());
        Block j = jigsaws.get(0);
        assertEquals(List.of(1, 0, 6), List.of(j.x(), j.y(), j.z()));
        assertEquals("west_up", j.state().getStringOr("orientation", ""));
        assertEquals("minecraft:building_entrance", j.nbt().getStringOr("name", ""));
        assertEquals("minecraft:mud_brick_stairs[facing=east]", j.nbt().getStringOr("final_state", ""));
        assertEquals(2, one.blocks().stream().filter(b -> b.id().equals("minecraft:structure_block")
                && b.nbt().getStringOr("metadata", "").equals(NS + ":guard_spawn")).count());
    }

    @Test
    void containersUseTheBarracksChestTableAndThePotTable() {
        Map<String, String> tables = Map.of("minecraft:chest", "chests/village/savanna/barracks", "minecraft:decorated_pot", "pots/village/decorated_pot");
        Map<String, Integer> counts = Map.of("minecraft:chest", 2, "minecraft:decorated_pot", 3);
        for (String id : tables.keySet()) {
            assertEquals(counts.get(id), one.all(id).size(), id);
            for (Block b : one.all(id)) {
                assertEquals(NS + ":" + tables.get(id), b.nbt().getStringOr("LootTable", ""), id);
                assertFalse(b.nbt().contains("Items"), id);
            }
        }
        assertEquals(0, one.all("minecraft:barrel").size(), "no barrels");
        assertEquals(2, one.all("minecraft:acacia_shelf").size());
    }

    @Test
    void threeCobwebsAndOnlyTheyAreProcessed() throws IOException {
        assertEquals(3, one.all("minecraft:cobweb").size());
        String list = resource("worldgen/processor_list/barracks_savanna.json");
        com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(list).getAsJsonObject();
        com.google.gson.JsonArray processors = root.getAsJsonArray("processors");
        assertEquals(1, processors.size());
        com.google.gson.JsonObject processor = processors.get(0).getAsJsonObject();
        assertEquals("minecraft:rule", processor.get("processor_type").getAsString());
        com.google.gson.JsonArray rules = processor.getAsJsonArray("rules");
        assertEquals(1, rules.size());
        com.google.gson.JsonObject rule = rules.get(0).getAsJsonObject();
        assertEquals("minecraft:cobweb", rule.getAsJsonObject("input_predicate").get("block").getAsString());
        assertEquals(0.5, rule.getAsJsonObject("input_predicate").get("probability").getAsDouble());
        assertEquals("minecraft:air", rule.get("output_state").getAsString());
    }

    @Test
    void thePoolUsesTheNewBarracksWithItsProcessorsAndTheLegacyIsInNoPool() throws IOException {
        for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy"))
            assertFalse(resource("worldgen/template_pool/village/" + style + "/garrison.json").contains("village/savanna/barracks\""), style);
        com.google.gson.JsonArray elements = com.google.gson.JsonParser.parseString(resource("worldgen/template_pool/village/savanna/garrison.json"))
                .getAsJsonObject().getAsJsonArray("elements");
        int found = 0;
        for (var e : elements) {
            com.google.gson.JsonObject o = e.getAsJsonObject();
            com.google.gson.JsonObject element = o.getAsJsonObject("element");
            if (!element.get("location").getAsString().equals(NS + ":village/savanna/barracks_1")) continue;
            found++;
            assertEquals(NS + ":barracks_savanna", element.get("processors").getAsString());
            assertEquals(2, o.get("weight").getAsInt());
        }
        assertEquals(1, found);
        assertEquals(NS + ":barracks_savanna", VillagePieces.processorsFor("savanna", "barracks_1"));
        assertEquals("minecraft:empty", VillagePieces.processorsFor("savanna", "barracks"));
    }

    @Test
    void theLegacyTemplateOfVersion010IsStillShipped() {
        assertEquals(List.of(10, 9, 13), size(legacy));
        assertFalse(legacy.all("minecraft:barrel").isEmpty(), "the legacy barracks keeps its barrels");
    }
}
