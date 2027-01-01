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

/** The savanna guard tower guard_tower_1 (11x15x6) and the legacy savanna/guard_tower template of version 0.1.0 (see tools/structures). */
class SavannaGuardTowerTest {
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
        one = template("guard_tower_1");
        legacy = template("guard_tower");
    }

    private static Template template(String name) throws IOException {
        CompoundTag root;
        try (InputStream in = SavannaGuardTowerTest.class.getResourceAsStream("/data/" + NS + "/structure/village/savanna/" + name + ".nbt")) {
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
        try (InputStream in = SavannaGuardTowerTest.class.getResourceAsStream("/data/" + NS + "/" + path)) {
            assertNotNull(in, path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void sizeEntrancesAndMarkers() {
        assertEquals(List.of(11, 15, 6), size(one));
        List<Block> jigsaws = one.all("minecraft:jigsaw");
        assertEquals(4, jigsaws.size());
        assertTrue(jigsaws.stream().allMatch(b -> b.y() == 0 && b.z() == 0
                && b.nbt().getStringOr("final_state", "").equals("minecraft:structure_void")));
        assertEquals(2, one.blocks().stream().filter(b -> b.id().equals("minecraft:structure_block")
                && b.nbt().getStringOr("metadata", "").equals(NS + ":guard_spawn")).count());
    }

    @Test
    void containersUseTheGuardTowerTablesAndThePotTable() {
        Map<String, String> tables = Map.of("minecraft:chest", "chests/village/savanna/guard_tower",
                "minecraft:barrel", "barrels/village/savanna/guard_tower", "minecraft:decorated_pot", "pots/village/decorated_pot");
        Map<String, Integer> counts = Map.of("minecraft:chest", 1, "minecraft:barrel", 3, "minecraft:decorated_pot", 2);
        for (String id : tables.keySet()) {
            assertEquals(counts.get(id), one.all(id).size(), id);
            for (Block b : one.all(id)) {
                assertEquals(NS + ":" + tables.get(id), b.nbt().getStringOr("LootTable", ""), id);
                assertFalse(b.nbt().contains("Items"), id);
            }
        }
        for (Block pot : one.all("minecraft:decorated_pot"))
            assertTrue(pot.nbt().getCompoundOrEmpty("sherds").toString().contains("heart_pottery_sherd"), "the pots keep their sherds");
    }

    @Test
    void theLadderToTheLookoutHasNoGaps() {
        assertEquals(List.of(4, 5, 6, 7, 8, 9), one.all("minecraft:ladder").stream().filter(b -> b.x() == 2 && b.z() == 3).map(Block::y).sorted().toList());
    }

    /** Every style's guard tower barrel table is a wrapper around the shared one. */
    @Test
    void guardTowerBarrelsHoldNoLanterns() throws IOException {
        assertFalse(resource("loot_table/barrels/village/guard_tower.json").contains("lantern"));
        for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy")) {
            String table = resource("loot_table/barrels/village/" + style + "/guard_tower.json");
            assertTrue(table.contains(NS + ":barrels/village/guard_tower\""), style);
            assertFalse(table.contains("lantern"), style);
        }
    }

    /** The guard tower shelf table is shared by every style. */
    @Test
    void guardTowerShelvesHoldNoLanterns() throws IOException {
        assertFalse(resource("loot_table/shelves/village/guard_tower.json").contains("lantern"));
    }

    @Test
    void theLegacyTemplateOfVersion010IsStillShippedButInNoPool() throws IOException {
        assertEquals(List.of(9, 19, 9), size(legacy));
        assertFalse(legacy.all("minecraft:jigsaw").isEmpty());
        String pool = resource("worldgen/template_pool/village/savanna/garrison.json");
        assertTrue(pool.contains(NS + ":village/savanna/guard_tower_1\""));
        assertFalse(pool.contains(NS + ":village/savanna/guard_tower\""));
    }
}
