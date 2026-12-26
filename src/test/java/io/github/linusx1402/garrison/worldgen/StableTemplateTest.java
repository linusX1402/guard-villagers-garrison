package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The shipped plains stable template keeps the building contract of tools/structures/GenStructures.java. */
class StableTemplateTest {
	private static final String NS = "guardvillagersgarrison";
	private static final Set<String> DECOR = Set.of("minecraft:armor_stand", "minecraft:item_frame",
			"minecraft:glow_item_frame", "minecraft:painting", "minecraft:cushion");

	private record Block(int x, int y, int z, String id, CompoundTag state, CompoundTag nbt) {
	}

	private static CompoundTag root;
	private static final List<Block> blocks = new ArrayList<>();

	@BeforeAll
	static void load() throws IOException {
		try (InputStream in = StableTemplateTest.class
				.getResourceAsStream("/data/" + NS + "/structure/village/plains/stable.nbt")) {
			assertNotNull(in, "plains stable template");
			root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
		}
		ListTag palette = root.getListOrEmpty("palette");
		for (CompoundTag block : root.getListOrEmpty("blocks").compoundStream().toList()) {
			ListTag pos = block.getListOrEmpty("pos");
			CompoundTag state = palette.getCompoundOrEmpty(block.getIntOr("state", -1));
			blocks.add(new Block(pos.getIntOr(0, -1), pos.getIntOr(1, -1), pos.getIntOr(2, -1),
					state.getStringOr("id", ""), state.getCompoundOrEmpty("properties"), block.getCompoundOrEmpty("nbt")));
		}
	}

	private static List<Block> jigsaws(String name) {
		return blocks.stream().filter(b -> b.id().equals("minecraft:jigsaw") && b.nbt().getStringOr("name", "").equals(name)).toList();
	}

	@Test
	void sizeAndEntranceAreWithinTheLimits() {
		ListTag size = root.getListOrEmpty("size");
		int sx = size.getIntOr(0, 0);
		int sz = size.getIntOr(2, 0);
		List<Block> entrances = jigsaws("minecraft:building_entrance");
		assertEquals(1, entrances.size());
		Block entrance = entrances.getFirst();
		assertEquals(1, entrance.y());
		// the hand build faces north; a rebuild facing another way needs these limits turned
		assertEquals("north_up", entrance.state().getStringOr("orientation", ""));
		assertTrue(sx <= 17, "width " + sx);
		assertTrue(entrance.x() <= 9 && sx - 1 - entrance.x() <= 9, "entrance x " + entrance.x() + " of " + sx);
		assertTrue(sz - entrance.z() + 1 <= 13, "depth " + sz + ", entrance z " + entrance.z());
	}

	@Test
	void spawnJigsawsFaceUpIntoTheAllowedPools() {
		List<Block> spawns = jigsaws("minecraft:bottom");
		assertEquals(blocks.stream().filter(b -> b.id().equals("minecraft:jigsaw")).count() - 1, spawns.size());
		Map<String, Integer> pools = new HashMap<>();
		for (Block spawn : spawns) {
			assertTrue(spawn.state().getStringOr("orientation", "").startsWith("up_"), "facing of " + spawn);
			assertFalse(spawn.nbt().getStringOr("final_state", "").isEmpty(), "final_state of " + spawn);
			pools.merge(spawn.nbt().getStringOr("pool", ""), 1, Integer::sum);
		}
		assertEquals(Map.of(NS + ":village/common/mounted_guards", 1, NS + ":village/common/horses", 1,
				"minecraft:village/plains/villagers", 2, "minecraft:village/common/cats", 1), pools);
	}

	@Test
	void holdsNoMobsAndNoStructureBlocksAndKeepsItsFloor() {
		for (CompoundTag entity : root.getListOrEmpty("entities").compoundStream().toList()) {
			String id = entity.getCompoundOrEmpty("nbt").getStringOr("id", "");
			assertTrue(DECOR.contains(id), "entity " + id);
		}
		assertTrue(blocks.stream().noneMatch(b -> b.id().equals("minecraft:structure_block")));
		assertTrue(blocks.stream().anyMatch(b -> b.y() == 0 && b.id().equals("minecraft:coarse_dirt")));
		assertTrue(blocks.stream().noneMatch(b -> b.y() == 0 && b.id().equals("minecraft:grass_block")));
		// the processor list turns these into path or grass at placement
		assertTrue(blocks.stream().anyMatch(b -> b.id().equals("minecraft:lime_wool")));
	}

	@Test
	void everyContainerHasAStableLootTableAndNoItems() {
		Set<String> tables = Set.of(NS + ":barrels/village/plains/stable", NS + ":barrels/village/plains/stable_loft",
				NS + ":chests/village/plains/stable", NS + ":pots/village/decorated_pot");
		Set<String> containers = Set.of("minecraft:barrel", "minecraft:chest", "minecraft:trapped_chest",
				"minecraft:decorated_pot");
		Set<String> found = new java.util.HashSet<>();
		for (Block block : blocks) {
			if (!containers.contains(block.id())) {
				continue;
			}
			String table = block.nbt().getStringOr("LootTable", "");
			assertTrue(tables.contains(table), "loot table of " + block);
			assertFalse(block.nbt().contains("Items") || block.nbt().contains("item"), "items in " + block);
			found.add(table);
		}
		assertEquals(tables, found);
	}
}
