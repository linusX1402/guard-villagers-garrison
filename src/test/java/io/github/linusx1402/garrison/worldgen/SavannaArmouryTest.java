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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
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

/** The savanna armoury template and its processor list armoury_savanna. */
class SavannaArmouryTest {
    private static final String NS = "guardvillagersgarrison";

    private record Block(String id, int y, CompoundTag nbt) {}

    private static final List<Block> BLOCKS = new ArrayList<>();

    @BeforeAll
    static void load() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        try (InputStream in = open("structure/village/savanna/armoury.nbt")) {
            CompoundTag root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            ListTag palette = root.getListOrEmpty("palette");
            for (CompoundTag b : root.getListOrEmpty("blocks").compoundStream().toList())
                BLOCKS.add(new Block(palette.getCompoundOrEmpty(b.getIntOr("state", -1)).getStringOr("id", ""),
                        b.getListOrEmpty("pos").getIntOr(1, -1), b.getCompoundOrEmpty("nbt")));
        }
    }

    private static InputStream open(String path) {
        InputStream in = SavannaArmouryTest.class.getResourceAsStream("/data/" + NS + "/" + path);
        assertNotNull(in, path);
        return in;
    }

    private static JsonObject json(String path) throws IOException {
        try (InputStreamReader reader = new InputStreamReader(open(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static long count(String id) {
        return BLOCKS.stream().filter(b -> b.id().equals("minecraft:" + id)).count();
    }

    @Test
    void groundLayerHoldsOnlyTheBuildingAndItsCoarseDirt() {
        Set<String> ground = new TreeSet<>();
        for (Block b : BLOCKS) if (b.y() == 0) ground.add(b.id());
        assertEquals(Set.of("minecraft:acacia_planks", "minecraft:coarse_dirt", "minecraft:red_terracotta"), ground);
        assertEquals(10, count("coarse_dirt"));
        // the processor list uses it as its marker
        assertEquals(0, count("lime_wool"));
    }

    @Test
    void hasTwoGuardMarkersAndSixEntrances() {
        assertEquals(2, BLOCKS.stream().filter(b -> b.nbt().getStringOr("metadata", "").equals(NS + ":guard_spawn")).count());
        assertEquals(6, count("jigsaw"));
    }

    @Test
    void theShelfUnderTheCushionIsTheSeat() throws IOException {
        try (InputStream in = open("structure/village/savanna/armoury.nbt")) {
            CompoundTag root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            ListTag at = root.getListOrEmpty("entities").compoundStream()
                    .filter(e -> e.getCompoundOrEmpty("nbt").getStringOr("id", "").equals("minecraft:cushion")).findFirst().orElseThrow().getListOrEmpty("blockPos");
            assertTrue(BuildingDecor.isSeatShelf("savanna", "armoury", at.getIntOr(0, -1), at.getIntOr(1, -1), at.getIntOr(2, -1)), "cushion at " + at);
            ListTag palette = root.getListOrEmpty("palette");
            long seats = root.getListOrEmpty("blocks").compoundStream().filter(b -> palette.getCompoundOrEmpty(b.getIntOr("state", -1)).getStringOr("id", "").endsWith("_shelf"))
                    .map(b -> b.getListOrEmpty("pos")).filter(p -> BuildingDecor.isSeatShelf("savanna", "armoury", p.getIntOr(0, -1), p.getIntOr(1, -1), p.getIntOr(2, -1))).count();
            assertEquals(1, seats);
        }
    }

    @Test
    void chestsHaveTheArmouryTableAndNoItems() {
        assertEquals(2, count("chest"));
        for (Block b : BLOCKS) {
            assertFalse(b.nbt().contains("Items"), "items in " + b);
            if (b.id().equals("minecraft:chest")) assertEquals(NS + ":chests/village/savanna/armoury", b.nbt().getStringOr("LootTable", ""));
        }
    }

    @Test
    void theRulesHaveTheSpecChances() throws IOException {
        JsonObject list = json("worldgen/processor_list/armoury_savanna.json");
        List<List<String>> got = new ArrayList<>();
        for (JsonElement processor : list.getAsJsonArray("processors")) {
            List<String> rules = new ArrayList<>();
            for (JsonElement e : processor.getAsJsonObject().getAsJsonArray("rules")) {
                JsonObject in = e.getAsJsonObject().getAsJsonObject("input_predicate"), at = e.getAsJsonObject().getAsJsonObject("location_predicate");
                rules.add((in.get("block").getAsString() + " " + (in.has("probability") ? in.get("probability").getAsString() : "always")
                        + (at.has("tag") ? " in " + at.get("tag").getAsString() : "") + " -> "
                        + e.getAsJsonObject().get("output_state").getAsString()).replace("minecraft:", ""));
            }
            got.add(rules);
        }
        // air is not placed by the legacy pool element, so the world keeps its own block there
        assertEquals(List.of(List.of("cobweb 0.5 -> air", "coarse_dirt 0.1 -> lime_wool"),
                List.of("lime_wool always in replaceable -> grass_block", "lime_wool always -> air")), got);
        var ops = RegistryOps.create(JsonOps.INSTANCE, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        assertEquals(2, StructureProcessorType.DIRECT_CODEC.parse(ops, list).getOrThrow().list().size());
    }

    @Test
    void theSavannaPoolUsesTheList() throws IOException {
        for (JsonElement e : json("worldgen/template_pool/village/savanna/garrison.json").getAsJsonArray("elements")) {
            JsonObject el = e.getAsJsonObject().getAsJsonObject("element");
            String expected = switch (el.get("location").getAsString()) {
                case NS + ":village/savanna/armoury" -> NS + ":armoury_savanna";
                case NS + ":village/savanna/barracks_1" -> NS + ":barracks_savanna";
                default -> "minecraft:empty";
            };
            assertEquals(expected, el.get("processors").getAsString());
            // only the legacy element leaves the terrain alone where the template has air
            assertEquals("minecraft:legacy_single_pool_element", el.get("element_type").getAsString());
        }
        assertEquals(NS + ":armoury_savanna", VillagePieces.processorsFor("savanna", "armoury"));
        assertEquals("minecraft:empty", VillagePieces.processorsFor("savanna", "barracks"));
    }
}
