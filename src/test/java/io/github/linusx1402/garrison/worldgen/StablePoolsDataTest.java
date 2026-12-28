package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

/** The stable's spawn pools and templates (village-stables.md section 2), read from the classpath. */
class StablePoolsDataTest {
    private static final String DATA = "/data/guardvillagersgarrison/";
    private static final String MOD = "guardvillagersgarrison:";
    /** Pool name and the spawn template it places. */
    private static final List<String[]> POOLS = List.of(
            new String[] {"horses", "horse"},
            new String[] {"mounted_guards", "mounted_guard"},
            new String[] {"camels", "camel"},
            new String[] {"mounted_camel_guards", "mounted_camel_guard"});

    private static InputStream open(String path) {
        InputStream in = StablePoolsDataTest.class.getResourceAsStream(DATA + path);
        assertNotNull(in, "missing resource " + DATA + path);
        return in;
    }

    private static CompoundTag template(String name) throws Exception {
        try (InputStream in = open("structure/village/common/spawn/" + name + ".nbt")) {
            return NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        }
    }

    private static JsonObject pool(String name) throws Exception {
        try (InputStream in = open("worldgen/template_pool/village/common/" + name + ".json")) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @Test
    void spawnTemplatesAreOneJigsawAndNoEntity() throws Exception {
        for (String[] entry : POOLS) {
            String name = entry[1];
            CompoundTag root = template(name);
            ListTag size = root.getListOrEmpty("size");
            assertEquals(3, size.size(), name);
            for (int i = 0; i < 3; i++) assertEquals(1, size.getIntOr(i, 0), name);
            assertEquals(0, root.getListOrEmpty("entities").size(), name);

            ListTag blocks = root.getListOrEmpty("blocks");
            assertEquals(1, blocks.size(), name);
            CompoundTag block = blocks.getCompoundOrEmpty(0);
            ListTag palette = root.getListOrEmpty("palette");
            assertEquals(1, palette.size(), name);
            CompoundTag state = palette.getCompoundOrEmpty(block.getIntOr("state", -1));
            assertEquals("minecraft:jigsaw", state.getStringOr("id", ""), name);
            assertEquals("down_south", state.getCompoundOrEmpty("properties").getStringOr("orientation", ""), name);

            CompoundTag nbt = block.getCompoundOrEmpty("nbt");
            assertEquals("minecraft:jigsaw", nbt.getStringOr("id", ""), name);
            assertEquals("minecraft:bottom", nbt.getStringOr("name", ""), name);
            assertEquals("minecraft:bottom", nbt.getStringOr("target", ""), name);
            assertEquals("minecraft:empty", nbt.getStringOr("pool", ""), name);
            assertEquals("minecraft:structure_void", nbt.getStringOr("final_state", ""), name);
            assertEquals("aligned", nbt.getStringOr("joint", ""), name);
        }
    }

    /** At the last jigsaw depth vanilla only offers the fallback, so the twin must hold the same element. */
    @Test
    void eachPoolFallsBackToATwinWithTheSameElement() throws Exception {
        for (String[] entry : POOLS) {
            String name = entry[0];
            JsonObject main = pool(name);
            JsonObject twin = pool(name + "_fallback");
            assertEquals(MOD + "village/common/" + name + "_fallback", main.get("fallback").getAsString(), name);
            assertEquals("minecraft:empty", twin.get("fallback").getAsString(), name);

            JsonArray elements = main.getAsJsonArray("elements");
            assertEquals(1, elements.size(), name);
            assertEquals(elements, twin.getAsJsonArray("elements"), name);

            JsonObject weighted = elements.get(0).getAsJsonObject();
            assertEquals(1, weighted.get("weight").getAsInt(), name);
            JsonObject element = weighted.getAsJsonObject("element");
            assertEquals("minecraft:legacy_single_pool_element", element.get("element_type").getAsString(), name);
            assertEquals("minecraft:empty", element.get("processors").getAsString(), name);
            assertEquals("rigid", element.get("projection").getAsString(), name);
            assertEquals(MOD + "village/common/spawn/" + entry[1], element.get("location").getAsString(), name);
            template(entry[1]);
        }
    }
}
