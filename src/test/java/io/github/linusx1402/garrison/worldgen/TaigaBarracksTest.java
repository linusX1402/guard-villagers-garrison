package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The taiga barracks barracks_1 (10x10x9, spruce) and the legacy taiga/barracks template of version 0.2.0 (see tools/structures). */
class TaigaBarracksTest {
    private static final String NS = "guardvillagersgarrison";

    private record Block(int x, int y, int z, String id, CompoundTag state, CompoundTag nbt) {}

    private record Template(ListTag size, List<Block> blocks) {
        List<Block> all(String id) { return blocks.stream().filter(b -> b.id().equals(id)).toList(); }
    }

    private static Template one;

    @BeforeAll
    static void load() throws IOException {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        one = template("barracks_1");
    }

    private static Template template(String name) throws IOException {
        CompoundTag root;
        try (InputStream in = TaigaBarracksTest.class.getResourceAsStream("/data/" + NS + "/structure/village/taiga/" + name + ".nbt")) {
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

    private static String resource(String path) throws IOException {
        try (InputStream in = TaigaBarracksTest.class.getResourceAsStream("/data/" + NS + "/" + path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void sizeEntranceAndMarkers() {
        assertEquals(List.of(10, 10, 9), List.of(one.size().getIntOr(0, 0), one.size().getIntOr(1, 0), one.size().getIntOr(2, 0)));
        List<Block> jigsaws = one.all("minecraft:jigsaw");
        assertEquals(1, jigsaws.size());
        Block j = jigsaws.get(0);
        assertEquals("minecraft:building_entrance", j.nbt().getStringOr("name", ""));
        assertEquals("minecraft:building_entrance", j.nbt().getStringOr("target", ""));
        assertEquals("minecraft:spruce_stairs[facing=east,half=bottom]", j.nbt().getStringOr("final_state", ""));
        assertEquals(2, one.blocks().stream().filter(b -> b.id().equals("minecraft:structure_block")
                && b.nbt().getStringOr("metadata", "").equals(NS + ":guard_spawn")).count());
    }

    @Test
    void containers() {
        List<Block> chests = one.all("minecraft:chest");
        assertEquals(1, chests.size());
        assertEquals(NS + ":chests/village/taiga/barracks", chests.get(0).nbt().getStringOr("LootTable", ""));
        assertFalse(chests.get(0).nbt().contains("Items"));
        assertEquals(0, one.all("minecraft:barrel").size(), "no barrels");
        assertEquals(0, one.all("minecraft:decorated_pot").size(), "no pots");
    }

    @Test
    void theTwoBedHeadShelvesStayEmpty() {
        for (int x : new int[] {4, 5})
            assertTrue(one.all("minecraft:spruce_shelf").stream().anyMatch(b -> b.x() == x && b.y() == 4 && b.z() == 6), "shelf at " + x + ",4,6");
        assertTrue(BuildingDecor.shelfStaysEmpty("taiga", "barracks", 4));
        assertFalse(BuildingDecor.shelfStaysEmpty("taiga", "barracks", 1));
        assertFalse(BuildingDecor.shelfStaysEmpty("taiga", "barracks", 2));
        assertFalse(BuildingDecor.shelfStaysEmpty("taiga", "guard_tower", 4));
        assertFalse(BuildingDecor.shelfStaysEmpty("taiga", "armoury", 4));
        assertEquals("barracks", BuildingDecor.shelfKind("taiga", "barracks"));
    }

    @Test
    void thePoolUsesTheNewBarracksAndTheLegacyIsInNoPool() throws IOException {
        for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy"))
            assertFalse(resource("worldgen/template_pool/village/" + style + "/garrison.json").contains("village/taiga/barracks\""), style);
        int found = 0;
        for (var e : JsonParser.parseString(resource("worldgen/template_pool/village/taiga/garrison.json")).getAsJsonObject().getAsJsonArray("elements")) {
            JsonObject o = e.getAsJsonObject(), element = o.getAsJsonObject("element");
            if (!element.get("location").getAsString().equals(NS + ":village/taiga/barracks_1")) continue;
            found++;
            assertEquals("minecraft:mossify_10_percent", element.get("processors").getAsString());
            assertEquals(2, o.get("weight").getAsInt());
        }
        assertEquals(1, found);
        assertEquals("minecraft:mossify_10_percent", VillagePieces.processorsFor("taiga", "barracks_1"));
    }

    @Test
    void theLegacyTemplateIsStillShipped() throws IOException {
        assertFalse(template("barracks").blocks().isEmpty());
    }
}
