package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The shipped stable templates keep the building contract of tools/structures/GenStructures.java. */
class StableTemplateTest {
	private static final String NS = "guardvillagersgarrison";
	private static final Set<String> DECOR = Set.of("minecraft:armor_stand", "minecraft:item_frame",
			"minecraft:glow_item_frame", "minecraft:painting", "minecraft:cushion");

	private record Block(int x, int y, int z, String id, CompoundTag state, CompoundTag nbt) {
	}

	private record Template(CompoundTag root, List<Block> blocks) {
		List<Block> jigsaws(String name) {
			return blocks.stream()
					.filter(b -> b.id().equals("minecraft:jigsaw") && b.nbt().getStringOr("name", "").equals(name)).toList();
		}
	}

	private static final Map<String, Template> TEMPLATES = new HashMap<>();

	@BeforeAll
	static void load() throws IOException {
		for (String style : List.of("plains", "desert")) {
			TEMPLATES.put(style, load(style));
		}
	}

	private static Template load(String style) throws IOException {
		CompoundTag root;
		try (InputStream in = StableTemplateTest.class
				.getResourceAsStream("/data/" + NS + "/structure/village/" + style + "/stable.nbt")) {
			assertNotNull(in, style + " stable template");
			root = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
		}
		List<Block> blocks = new ArrayList<>();
		ListTag palette = root.getListOrEmpty("palette");
		for (CompoundTag block : root.getListOrEmpty("blocks").compoundStream().toList()) {
			ListTag pos = block.getListOrEmpty("pos");
			CompoundTag state = palette.getCompoundOrEmpty(block.getIntOr("state", -1));
			blocks.add(new Block(pos.getIntOr(0, -1), pos.getIntOr(1, -1), pos.getIntOr(2, -1),
					state.getStringOr("id", ""), state.getCompoundOrEmpty("properties"), block.getCompoundOrEmpty("nbt")));
		}
		return new Template(root, blocks);
	}

	@Test
	void sizeAndEntranceAreWithinTheLimits() {
		TEMPLATES.forEach((style, template) -> {
			ListTag size = template.root().getListOrEmpty("size");
			int sx = size.getIntOr(0, 0);
			int sz = size.getIntOr(2, 0);
			List<Block> entrances = template.jigsaws("minecraft:building_entrance");
			assertEquals(1, entrances.size(), style);
			Block entrance = entrances.getFirst();
			assertEquals(1, entrance.y(), style);
			// the hand builds face north; a rebuild facing another way needs these limits turned
			assertEquals("north_up", entrance.state().getStringOr("orientation", ""), style);
			assertTrue(sx <= 17, style + " width " + sx);
			assertTrue(entrance.x() <= 9 && sx - 1 - entrance.x() <= 9, style + " entrance x " + entrance.x() + " of " + sx);
			assertTrue(sz - entrance.z() <= 14, style + " depth " + sz + ", entrance z " + entrance.z());
		});
	}

	@Test
	void spawnJigsawsFaceUpIntoTheAllowedPools() {
		assertEquals(Map.of(NS + ":village/common/mounted_guards", 1, NS + ":village/common/horses", 1,
				"minecraft:village/plains/villagers", 2, "minecraft:village/common/cats", 1), spawnPools("plains"));
		assertEquals(Map.of(NS + ":village/common/mounted_camel_guards", 1, NS + ":village/common/camels", 1,
				"minecraft:village/desert/villagers", 2), spawnPools("desert"));
	}

	private static Map<String, Integer> spawnPools(String style) {
		Template template = TEMPLATES.get(style);
		List<Block> spawns = template.jigsaws("minecraft:bottom");
		assertEquals(template.blocks().stream().filter(b -> b.id().equals("minecraft:jigsaw")).count() - 1, spawns.size());
		Map<String, Integer> pools = new HashMap<>();
		for (Block spawn : spawns) {
			assertTrue(spawn.state().getStringOr("orientation", "").startsWith("up_"), "facing of " + spawn);
			assertFalse(spawn.nbt().getStringOr("final_state", "").isEmpty(), "final_state of " + spawn);
			pools.merge(spawn.nbt().getStringOr("pool", ""), 1, Integer::sum);
		}
		return pools;
	}

	@Test
	void onlyTheDesertStableHasAGuardMarker() {
		assertEquals(0, guardMarkers("plains"));
		assertEquals(1, guardMarkers("desert"));
	}

	private static long guardMarkers(String style) {
		return TEMPLATES.get(style).blocks().stream()
				.filter(b -> b.nbt().getStringOr("metadata", "").equals(NS + ":guard_spawn")).count();
	}

	@Test
	void holdsNoMobsAndNoSaveBlocksAndKeepsItsFloor() {
		TEMPLATES.forEach((style, template) -> {
			for (CompoundTag entity : template.root().getListOrEmpty("entities").compoundStream().toList()) {
				String id = entity.getCompoundOrEmpty("nbt").getStringOr("id", "");
				assertTrue(DECOR.contains(id), style + " entity " + id);
			}
			assertTrue(template.blocks().stream().noneMatch(b -> b.id().equals("minecraft:structure_block")
					&& !b.state().getStringOr("mode", "").equals("data")), style);
			assertTrue(template.blocks().stream().noneMatch(b -> b.y() == 0 && b.id().equals("minecraft:grass_block")), style);
		});
		assertTrue(TEMPLATES.get("plains").blocks().stream()
				.anyMatch(b -> b.y() == 0 && b.id().equals("minecraft:coarse_dirt")));
		// the processor list turns some of the sand into sandstone at placement
		assertTrue(TEMPLATES.get("desert").blocks().stream()
				.anyMatch(b -> b.y() == 0 && b.id().equals("minecraft:sand")));
		// the processor list turns these into path or grass at placement
		assertTrue(TEMPLATES.get("plains").blocks().stream().anyMatch(b -> b.id().equals("minecraft:lime_wool")));
	}

	@Test
	void everyContainerHasAStableLootTableAndNoItems() {
		String pot = NS + ":pots/village/decorated_pot";
		assertEquals(Set.of(NS + ":barrels/village/plains/stable", NS + ":barrels/village/plains/stable_loft",
				NS + ":chests/village/plains/stable", pot), lootTables("plains"));
		assertEquals(Set.of(NS + ":barrels/village/desert/stable_loft", NS + ":chests/village/desert/stable",
				NS + ":chests/village/desert/stable_fletcher", pot), lootTables("desert"));
	}

	/** The fletcher room's chest stands in front of the grindstone room's. */
	@Test
	void theDesertChestsHaveTheirOwnTables() {
		Map<String, String> chests = new HashMap<>();
		for (Block block : TEMPLATES.get("desert").blocks()) {
			if (block.id().equals("minecraft:chest")) {
				chests.put(block.x() + "," + block.y() + "," + block.z(), block.nbt().getStringOr("LootTable", ""));
			}
		}
		assertEquals(Map.of("11,1,7", NS + ":chests/village/desert/stable_fletcher",
				"11,1,9", NS + ":chests/village/desert/stable"), chests);
	}

	private static Set<String> lootTables(String style) {
		Set<String> containers = Set.of("minecraft:barrel", "minecraft:chest", "minecraft:trapped_chest",
				"minecraft:decorated_pot");
		Set<String> found = new HashSet<>();
		for (Block block : TEMPLATES.get(style).blocks()) {
			if (!containers.contains(block.id())) {
				continue;
			}
			assertFalse(block.nbt().contains("Items") || block.nbt().contains("item"), "items in " + block);
			found.add(block.nbt().getStringOr("LootTable", ""));
		}
		return found;
	}
}
