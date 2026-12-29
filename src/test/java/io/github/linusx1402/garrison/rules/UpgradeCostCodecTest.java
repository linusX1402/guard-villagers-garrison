package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.rules.UpgradeCost.CostEntry;
import java.util.stream.IntStream;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

/** M4-S2: the upgrade cost file format. */
class UpgradeCostCodecTest {
    private static com.mojang.serialization.DataResult<UpgradeCost> read(String json) {
        JsonElement el = JsonParser.parseString(json);
        return UpgradeCost.CODEC.parse(JsonOps.INSTANCE, el);
    }

    @Test
    void readsItemsAndTags() {
        UpgradeCost c = read("{\"items\":[{\"item\":\"minecraft:emerald\",\"count\":32},{\"tag\":\"minecraft:logs\",\"count\":64}]}").getOrThrow();
        assertEquals(2, c.entries().size());
        assertEquals(new CostEntry(Identifier.parse("minecraft:emerald"), false, 32), c.entries().get(0));
        assertEquals(new CostEntry(Identifier.parse("minecraft:logs"), true, 64), c.entries().get(1));
    }

    @Test
    void roundTrips() {
        UpgradeCost c = read("{\"items\":[{\"tag\":\"minecraft:logs\",\"count\":4096},{\"item\":\"minecraft:diamond\",\"count\":1}]}").getOrThrow();
        JsonElement json = UpgradeCost.CODEC.encodeStart(JsonOps.INSTANCE, c).getOrThrow();
        assertEquals(c, UpgradeCost.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
    }

    @Test
    void rejectsBadCounts() {
        assertTrue(read("{\"items\":[{\"item\":\"minecraft:emerald\",\"count\":0}]}").error().isPresent());
        assertTrue(read("{\"items\":[{\"item\":\"minecraft:emerald\",\"count\":4097}]}").error().isPresent());
        assertTrue(read("{\"items\":[{\"item\":\"minecraft:emerald\",\"count\":-3}]}").error().isPresent());
        assertTrue(read("{\"items\":[{\"item\":\"minecraft:emerald\"}]}").error().isPresent());
    }

    @Test
    void needsExactlyOneOfItemAndTag() {
        assertTrue(read("{\"items\":[{\"count\":5}]}").error().isPresent(), "neither");
        assertTrue(read("{\"items\":[{\"item\":\"minecraft:emerald\",\"tag\":\"minecraft:logs\",\"count\":5}]}").error().isPresent(), "both");
    }

    @Test
    void limitsTheEntryList() {
        assertTrue(read("{\"items\":[]}").error().isPresent(), "empty is refused, never free");
        String one = "{\"item\":\"minecraft:%s\",\"count\":1}";
        String[] names = {"emerald", "diamond", "gold_ingot", "iron_ingot", "stick", "coal", "dirt", "sand", "gravel"};
        String eight = String.join(",", IntStream.range(0, 8).mapToObj(i -> one.formatted(names[i])).toList());
        String nine = String.join(",", IntStream.range(0, 9).mapToObj(i -> one.formatted(names[i])).toList());
        assertTrue(read("{\"items\":[" + eight + "]}").result().isPresent());
        assertTrue(read("{\"items\":[" + nine + "]}").error().isPresent());
    }

    @Test
    void rejectsDuplicateEntries() {
        assertTrue(read("{\"items\":[{\"item\":\"minecraft:emerald\",\"count\":1},{\"item\":\"minecraft:emerald\",\"count\":2}]}").error().isPresent());
    }

    @Test
    void shippedFilesAreValid() throws Exception {
        for (String level : new String[] {"hamlet", "village", "town", "castle"}) {
            try (var in = getClass().getResourceAsStream("/data/guardvillagersgarrison/upgrade_costs/" + level + ".json")) {
                assertNotNull(in, level);
                String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertTrue(read(text).result().isPresent(), level + ": " + read(text).error());
            }
        }
    }
}
