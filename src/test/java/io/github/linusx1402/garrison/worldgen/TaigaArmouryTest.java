package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The taiga armoury armoury_1 (9x6x8, spruce) and the legacy taiga/armoury template. */
class TaigaArmouryTest {
    private static final String NS = "guardvillagersgarrison";

    private static CompoundTag root, legacy;

    @BeforeAll
    static void load() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        root = read("armoury_1");
        legacy = read("armoury");
    }

    private static CompoundTag read(String name) throws IOException {
        try (InputStream in = TaigaArmouryTest.class.getResourceAsStream("/data/" + NS + "/structure/village/taiga/" + name + ".nbt")) {
            assertNotNull(in, name);
            return NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        }
    }

    private static List<CompoundTag> blocks(String id) {
        ListTag palette = root.getListOrEmpty("palette");
        return root.getListOrEmpty("blocks").compoundStream()
                .filter(b -> palette.getCompoundOrEmpty(b.getIntOr("state", -1)).getStringOr("id", "").equals(id)).toList();
    }

    private static String resource(String path) throws IOException {
        try (InputStream in = TaigaArmouryTest.class.getResourceAsStream("/data/" + NS + "/" + path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void sizeEntranceAndMarkers() {
        ListTag size = root.getListOrEmpty("size");
        assertEquals(List.of(9, 6, 8), List.of(size.getIntOr(0, 0), size.getIntOr(1, 0), size.getIntOr(2, 0)));
        List<CompoundTag> jigsaws = blocks("minecraft:jigsaw");
        assertEquals(1, jigsaws.size());
        CompoundTag nbt = jigsaws.get(0).getCompoundOrEmpty("nbt");
        assertEquals("minecraft:structure_void", nbt.getStringOr("final_state", ""));
        assertEquals("east_up", root.getListOrEmpty("palette").getCompoundOrEmpty(jigsaws.get(0).getIntOr("state", -1))
                .getCompoundOrEmpty("properties").getStringOr("orientation", ""));
        assertEquals(2, blocks("minecraft:structure_block").stream().filter(b -> b.getCompoundOrEmpty("nbt").getStringOr("metadata", "").equals(NS + ":guard_spawn")).count());
    }

    @Test
    void contents() {
        assertEquals(3, blocks("minecraft:spruce_shelf").size());
        List<CompoundTag> chests = blocks("minecraft:chest"), barrels = blocks("minecraft:barrel");
        assertEquals(1, chests.size());
        assertEquals(1, barrels.size());
        assertEquals(NS + ":chests/village/taiga/armoury", chests.get(0).getCompoundOrEmpty("nbt").getStringOr("LootTable", ""));
        assertEquals(NS + ":barrels/village/taiga/armoury", barrels.get(0).getCompoundOrEmpty("nbt").getStringOr("LootTable", ""));
        assertEquals(3, root.getListOrEmpty("entities").compoundStream()
                .filter(e -> e.getCompoundOrEmpty("nbt").getStringOr("id", "").equals("minecraft:armor_stand")).count());
    }

    @Test
    void thePoolUsesTheNewArmouryAndTheLegacyIsInNoPool() throws IOException {
        for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy"))
            assertFalse(resource("worldgen/template_pool/village/" + style + "/garrison.json").contains("village/taiga/armoury\""), style);
        int found = 0;
        for (var e : JsonParser.parseString(resource("worldgen/template_pool/village/taiga/garrison.json")).getAsJsonObject().getAsJsonArray("elements")) {
            JsonObject o = e.getAsJsonObject();
            if (!o.getAsJsonObject("element").get("location").getAsString().equals(NS + ":village/taiga/armoury_1")) continue;
            found++;
            assertEquals(1, o.get("weight").getAsInt());
        }
        assertEquals(1, found);
        assertFalse(legacy.getListOrEmpty("blocks").isEmpty());
    }

    @Test
    void theArmouryVillagersPatternAcceptsTheVariant() throws ReflectiveOperationException {
        Field f = ArmouryVillagers.class.getDeclaredField("ARMOURY");
        f.setAccessible(true);
        Pattern pattern = (Pattern) f.get(null);
        assertTrue(pattern.matcher("village/taiga/armoury_1").matches());
        assertTrue(pattern.matcher("village/taiga/armoury").matches());
        assertFalse(pattern.matcher("village/taiga/barracks_1").matches());
    }
}
