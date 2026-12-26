package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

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
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class StableProcessorListTest {
    private static JsonObject read(String path) throws IOException {
        try (InputStream in = StableProcessorListTest.class.getResourceAsStream("/data/guardvillagersgarrison/worldgen/" + path)) {
            assertNotNull(in, path);
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return JsonParser.parseReader(reader).getAsJsonObject();
            }
        }
    }

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void theGameCanReadTheList() throws IOException {
        var ops = RegistryOps.create(JsonOps.INSTANCE, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        var list = StructureProcessorType.DIRECT_CODEC.parse(ops, read("processor_list/stable_plains.json")).getOrThrow();
        assertEquals(1, list.list().size());
    }

    /** One rule as "input chance output", in order; the first match per block wins. */
    @Test
    void rulesHaveTheSpecChances() throws IOException {
        List<String> rules = new ArrayList<>();
        for (JsonElement processor : read("processor_list/stable_plains.json").getAsJsonArray("processors")) {
            assertEquals("minecraft:rule", processor.getAsJsonObject().get("processor_type").getAsString());
            for (JsonElement element : processor.getAsJsonObject().getAsJsonArray("rules")) {
                JsonObject rule = element.getAsJsonObject();
                JsonObject input = rule.getAsJsonObject("input_predicate");
                // decoded like the game does: it ignores keys it does not know, so the raw JSON proves nothing
                BlockState output = BlockState.CODEC.parse(JsonOps.INSTANCE, rule.get("output_state")).getOrThrow();
                String chance = input.has("probability") ? input.get("probability").getAsString() : "always";
                String facing = output.hasProperty(AnvilBlock.FACING) ? "[" + output.getValue(AnvilBlock.FACING).getSerializedName() + "]" : "";
                rules.add((input.get("block").getAsString() + " " + chance + " " + BuiltInRegistries.BLOCK.getKey(output.getBlock()) + facing)
                        .replace("minecraft:", ""));
            }
        }
        assertEquals(List.of(
                "cobblestone 0.1 mossy_cobblestone",
                "coarse_dirt 0.3 grass_block",
                "coarse_dirt 0.4286 gravel",
                "damaged_anvil 0.2 chipped_anvil[south]",
                "cobweb 0.5 air",
                "lime_wool 0.5 dirt_path",
                "lime_wool always grass_block"), rules);
    }

    @Test
    void plainsPoolUsesTheListForTheStableOnly() throws IOException {
        List<String> uses = new ArrayList<>();
        for (JsonElement element : read("template_pool/village/plains/garrison.json").getAsJsonArray("elements")) {
            JsonObject e = element.getAsJsonObject().getAsJsonObject("element");
            if (e.get("processors").getAsString().equals("guardvillagersgarrison:stable_plains")) uses.add(e.get("location").getAsString());
        }
        assertEquals(List.of("guardvillagersgarrison:village/plains/stable"), uses);
    }
}
