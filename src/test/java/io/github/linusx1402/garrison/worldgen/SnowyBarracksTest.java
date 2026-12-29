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
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The snowy barracks barracks_1 (10x10x13) and the legacy snowy/barracks template of version 0.1.0 (see tools/structures). */
class SnowyBarracksTest {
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
        try (InputStream in = SnowyBarracksTest.class.getResourceAsStream("/data/" + NS + "/structure/village/snowy/" + name + ".nbt")) {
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

    @Test
    void sizeEntranceAndMarkers() {
        assertEquals(List.of(10, 10, 13), List.of(one.size().getIntOr(0, 0), one.size().getIntOr(1, 0), one.size().getIntOr(2, 0)));
        List<Block> jigsaws = one.all("minecraft:jigsaw");
        assertEquals(1, jigsaws.size());
        assertEquals("minecraft:spruce_planks", jigsaws.get(0).nbt().getStringOr("final_state", ""));
        assertEquals(2, one.blocks().stream().filter(b -> b.id().equals("minecraft:structure_block")
                && b.nbt().getStringOr("metadata", "").equals(NS + ":guard_spawn")).count());
    }

    @Test
    void fiveShelvesOneOnTheGroundFloorAllEmpty() {
        List<Block> shelves = one.blocks().stream().filter(b -> b.id().endsWith("_shelf")).toList();
        assertEquals(5, shelves.size());
        assertEquals(1, shelves.stream().filter(b -> BuildingDecor.shelfStaysEmpty("snowy", "barracks", b.y())).count());
        Block ground = shelves.stream().filter(b -> BuildingDecor.shelfStaysEmpty("snowy", "barracks", b.y())).findFirst().orElseThrow();
        assertEquals(List.of(6, 2, 2), List.of(ground.x(), ground.y(), ground.z()));
        assertEquals(List.of(6, 7), shelves.stream().filter(b -> b != ground).map(Block::y).distinct().sorted().toList().stream()
                .map(y -> y).toList());
        assertTrue(shelves.stream().allMatch(b -> !b.nbt().contains("Items") || b.nbt().getListOrEmpty("Items").isEmpty()));
    }

    @Test
    void theLadderToTheLoftHasNoGaps() {
        for (int y = 2; y <= 5; y++) {
            int yy = y;
            assertTrue(one.blocks().stream().anyMatch(b -> b.id().equals("minecraft:ladder") && b.x() == 3 && b.y() == yy && b.z() == 2),
                    "ladder at 3," + y + ",2");
        }
    }

    @Test
    void theLegacyTemplateOfVersion010IsStillShippedButInNoPool() throws IOException {
        assertEquals(List.of(10, 10, 13), List.of(legacy.size().getIntOr(0, 0), legacy.size().getIntOr(1, 0), legacy.size().getIntOr(2, 0)));
        assertFalse(legacy.all("minecraft:jigsaw").isEmpty());
        try (InputStream in = SnowyBarracksTest.class.getResourceAsStream("/data/" + NS + "/worldgen/template_pool/village/snowy/garrison.json")) {
            assertNotNull(in);
            String pool = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(pool.contains(NS + ":village/snowy/barracks_1\""));
            assertFalse(pool.contains(NS + ":village/snowy/barracks\""));
        }
    }
}
