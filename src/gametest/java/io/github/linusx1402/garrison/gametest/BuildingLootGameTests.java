package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The 15 shipped building templates (built by tools/structures/GenStructures.java from the hand builds) and the container
 * loot tables the importer points them at.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class BuildingLootGameTests {
    private static final List<String> STYLES = List.of("plains", "desert", "savanna", "taiga", "snowy");
    private static final List<String> TYPES = List.of("barracks", "guard_tower", "armoury");
    private static final String MARKER = GarrisonMod.MOD_ID + ":guard_spawn";
    private static final String ENTRANCE = "minecraft:building_entrance";
    private static final int ROLLS = 50;

    private BuildingLootGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Identifier templates = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "building_templates");
        event.registerTest(templates, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(templates), Identifier.withDefaultNamespace("empty"), 100, 1, true),
                BuildingLootGameTests::buildingTemplates));
        Identifier tables = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "container_loot_no_torches");
        event.registerTest(tables, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(tables), Identifier.withDefaultNamespace("empty"), 200, 1, true),
                BuildingLootGameTests::containerLootHasNoTorches));
    }

    private static ResourceKey<LootTable> key(String id) {
        return ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(id));
    }

    // ------------------------------------------------------------------ templates

    private static void buildingTemplates(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        var manager = helper.getLevel().getStructureTemplateManager();
        List<String> problems = new ArrayList<>();
        for (String style : STYLES) for (String type : TYPES) {
            String name = style + "/" + type;
            StructureTemplate template = manager.getOrEmpty(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/" + name));
            if (template.getSize().getX() == 0) { problems.add(name + ": template did not load"); continue; }
            var settings = new StructurePlaceSettings();

            var jigsaws = template.filterBlocks(BlockPos.ZERO, settings, Blocks.JIGSAW);
            if (jigsaws.size() != 1) problems.add(name + ": " + jigsaws.size() + " jigsaws, needs 1");
            for (var jigsaw : jigsaws) {
                CompoundTag nbt = jigsaw.nbt();
                if (nbt == null || !ENTRANCE.equals(nbt.getStringOr("name", "")) || !ENTRANCE.equals(nbt.getStringOr("target", "")))
                    problems.add(name + ": the jigsaw is not " + ENTRANCE);
                String finalState = nbt == null ? "" : nbt.getStringOr("final_state", "");
                boolean snowyWithDoor = style.equals("snowy") && !type.equals("armoury");
                if (snowyWithDoor && !finalState.equals("minecraft:spruce_planks"))
                    problems.add(name + ": jigsaw final_state is " + finalState + ", needs minecraft:spruce_planks");
            }

            long markers = template.filterBlocks(BlockPos.ZERO, settings, Blocks.STRUCTURE_BLOCK).stream()
                    .filter(b -> b.nbt() != null && MARKER.equals(b.nbt().getStringOr("metadata", ""))).count();
            if (markers != 2) problems.add(name + ": " + markers + " guard markers, needs 2");

            for (Tag e : template.save(new CompoundTag()).getListOrEmpty("entities")) {
                String id = ((CompoundTag) e).getCompoundOrEmpty("nbt").getStringOr("id", "?");
                if (id.equals("guardvillagers:guard") || id.equals("minecraft:item")) problems.add(name + ": saved entity " + id);
            }

            for (Block container : new Block[]{Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL})
                for (var info : template.filterBlocks(BlockPos.ZERO, settings, container)) {
                    String at = name + " " + container.getDescriptionId() + " " + info.pos().toShortString();
                    CompoundTag nbt = info.nbt();
                    String table = nbt == null ? "" : nbt.getStringOr("LootTable", "");
                    if (table.isEmpty()) { problems.add(at + ": no LootTable"); continue; }
                    if (nbt.contains("Items")) problems.add(at + ": has Items");
                    if (server.reloadableRegistries().getLootTable(key(table)) == LootTable.EMPTY)
                        problems.add(at + ": LootTable " + table + " does not resolve");
                }
        }
        helper.assertTrue(problems.isEmpty(), "building templates: " + String.join("; ", problems));
        helper.succeed();
    }

    // ------------------------------------------------------------------ loot

    /** Rolls every chest and barrel table of the mod (bases, addons, wrappers) and fails on a torch. */
    private static void containerLootHasNoTorches(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        List<String> ids = new ArrayList<>();
        server.getResourceManager().listResources("loot_table", id -> id.getNamespace().equals(GarrisonMod.MOD_ID) && id.getPath().endsWith(".json"))
                .keySet().forEach(id -> {
                    String path = id.getPath().substring("loot_table/".length(), id.getPath().length() - ".json".length());
                    if (path.startsWith("chests/") || path.startsWith("barrels/") || path.startsWith("village/"))
                        ids.add(GarrisonMod.MOD_ID + ":" + path);
                });
        helper.assertTrue(ids.size() >= 48, "expected at least 48 container tables, found " + ids.size() + ": " + ids);
        LootParams params = new LootParams.Builder(helper.getLevel()).withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                .create(LootContextParamSets.CHEST);
        List<String> problems = new ArrayList<>();
        for (String id : ids) {
            LootTable table = server.reloadableRegistries().getLootTable(key(id));
            if (table == LootTable.EMPTY) { problems.add(id + " does not resolve"); continue; }
            for (int i = 0; i < ROLLS; i++)
                for (ItemStack stack : table.getRandomItems(params, RandomSource.create(i * 7919L + id.hashCode())))
                    if (stack.is(Items.TORCH)) problems.add(id + " rolled a torch");
        }
        helper.assertTrue(problems.isEmpty(), "container loot: " + String.join("; ", problems));
        helper.succeed();
    }
}
