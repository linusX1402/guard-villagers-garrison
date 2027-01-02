package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.BuildingDecor;
import io.github.linusx1402.garrison.worldgen.BuildingDecorProcessor;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.phys.AABB;
import tallestegg.guardvillagers.common.entities.Guard;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.DecoratedPotBlockEntity;
import net.minecraft.world.level.block.entity.PotDecorations;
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
    /** The template names of the given building types in a style: the plains has guard_tower_1 and guard_tower_2 in place of guard_tower, the snowy and savanna barracks are barracks_1, the savanna guard tower guard_tower_1. */
    static List<String> templateNames(String style, List<String> types) {
        List<String> out = new ArrayList<>();
        for (String type : types) {
            if (style.equals("plains") && type.equals("guard_tower")) { out.add("guard_tower_1"); out.add("guard_tower_2"); }
            else if ((style.equals("snowy") || style.equals("savanna") || style.equals("taiga")) && type.equals("barracks")) out.add("barracks_1");
            else if (style.equals("taiga") && type.equals("armoury")) out.add("armoury_1");
            else if (style.equals("savanna") && type.equals("guard_tower")) out.add("guard_tower_1");
            else out.add(type);
        }
        return out;
    }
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
        register(event, "decor_bed_halves", BuildingLootGameTests::bedHalves);
        register(event, "decor_cushion_colours", BuildingLootGameTests::cushionColours);
        register(event, "decor_bookshelf_states", BuildingLootGameTests::bookshelfStates);
        register(event, "decor_deterministic", BuildingLootGameTests::deterministic);
        register(event, "decor_shelf_contents", BuildingLootGameTests::shelfContents);
        register(event, "decor_armour_stands", BuildingLootGameTests::armourStands);
        register(event, "desert_barracks", BuildingLootGameTests::desertBarracks);
        register(event, "plains_barracks", BuildingLootGameTests::plainsBarracks);
        register(event, "plains_guard_tower_2", BuildingLootGameTests::plainsGuardTower2);
        register(event, "savanna_guard_tower_1", BuildingLootGameTests::savannaGuardTower1);
        register(event, "savanna_barracks_1", BuildingLootGameTests::savannaBarracks1);
        register(event, "taiga_barracks_1", BuildingLootGameTests::taigaBarracks1);
        register(event, "taiga_armoury_1", BuildingLootGameTests::taigaArmoury1);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 400, 1, true), body));
    }

    private static ResourceKey<LootTable> key(String id) {
        return ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(id));
    }

    // ------------------------------------------------------------------ templates

    private static void buildingTemplates(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        var manager = helper.getLevel().getStructureTemplateManager();
        List<String> problems = new ArrayList<>();
        for (String style : STYLES) for (String type : templateNames(style, TYPES)) {
            String name = style + "/" + type;
            StructureTemplate template = manager.getOrEmpty(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/" + name));
            if (template.getSize().getX() == 0) { problems.add(name + ": template did not load"); continue; }
            var settings = new StructurePlaceSettings();

            var jigsaws = template.filterBlocks(BlockPos.ZERO, settings, Blocks.JIGSAW);
            if (jigsaws.isEmpty()) problems.add(name + ": no jigsaw, needs at least 1");
            for (var jigsaw : jigsaws) {
                CompoundTag nbt = jigsaw.nbt();
                if (nbt != null && (nbt.getStringOr("target", "").equals(GarrisonMod.MOD_ID + ":cellar")
                        || nbt.getStringOr("pool", "").equals("minecraft:village/common/cats"))) continue;
                if (nbt == null || !ENTRANCE.equals(nbt.getStringOr("name", "")) || !ENTRANCE.equals(nbt.getStringOr("target", "")))
                    problems.add(name + ": the jigsaw is not " + ENTRANCE);
                String finalState = nbt == null ? "" : nbt.getStringOr("final_state", "");
                boolean snowyWithDoor = style.equals("snowy") && !type.equals("armoury");
                if (snowyWithDoor && !finalState.equals("minecraft:spruce_planks"))
                    problems.add(name + ": jigsaw final_state is " + finalState + ", needs minecraft:spruce_planks");
            }

            if (GuardSpawns.markerCount(template) < 1) problems.add(name + ": no guard marker, needs at least 1");

            for (Tag e : template.save(new CompoundTag()).getListOrEmpty("entities")) {
                String id = ((CompoundTag) e).getCompoundOrEmpty("nbt").getStringOr("id", "?");
                if (id.equals("guardvillagers:guard") || id.equals("minecraft:item")) problems.add(name + ": saved entity " + id);
            }

            for (Block container : new Block[]{Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.DECORATED_POT})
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

    /** Rolls every chest, barrel, pot and decor table of the mod (bases, addons, wrappers, shelves, stands) and fails on a torch. */
    private static void containerLootHasNoTorches(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        List<String> ids = new ArrayList<>();
        server.getResourceManager().listResources("loot_table", id -> id.getNamespace().equals(GarrisonMod.MOD_ID) && id.getPath().endsWith(".json"))
                .keySet().forEach(id -> {
                    String path = id.getPath().substring("loot_table/".length(), id.getPath().length() - ".json".length());
                    if (path.startsWith("chests/") || path.startsWith("barrels/") || path.startsWith("village/")
                            || path.startsWith("shelves/") || path.startsWith("equipment/") || path.startsWith("pots/"))
                        ids.add(GarrisonMod.MOD_ID + ":" + path);
                });
        helper.assertTrue(ids.size() >= 55, "expected at least 55 container and decor tables, found " + ids.size() + ": " + ids);
        LootParams params = new LootParams.Builder(helper.getLevel()).withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                .create(LootContextParamSets.CHEST);
        List<String> problems = new ArrayList<>();
        for (String id : ids) {
            LootTable table = server.reloadableRegistries().getLootTable(key(id));
            if (table == LootTable.EMPTY) { problems.add(id + " does not resolve"); continue; }
            for (int i = 0; i < ROLLS; i++)
                for (ItemStack stack : table.getRandomItems(params, RandomSource.create(i * 7919L + id.hashCode()))) {
                    if (stack.is(Items.TORCH)) problems.add(id + " rolled a torch");
                    if (stack.is(Items.TIPPED_ARROW) && hasPositiveEffect(stack)) problems.add(id + " rolled an arrow with a positive effect");
                }
        }
        helper.assertTrue(problems.isEmpty(), "container loot: " + String.join("; ", problems));
        helper.succeed();
    }

    private static boolean hasPositiveEffect(ItemStack stack) {
        for (MobEffectInstance effect : stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects())
            if (effect.getEffect().value().isBeneficial()) return true;
        return false;
    }

    // ------------------------------------------------------------------ worldgen decor (BuildingDecorProcessor)

    /** A building placed like world generation places it, one {@code place()} call per part of its box. */
    private record Placed(String name, String style, BoundingBox box, StructureTemplate template) {}

    /**
     * Places a building {@code y} blocks above the test, nudged by {@code n} so every placement has its own seed. Every
     * placement goes to the same loaded spot and is removed again by {@link #remove} in the same tick.
     */
    private static Placed place(GameTestHelper helper, String style, String type, int n, int parts) {
        ServerLevel level = helper.getLevel();
        var templates = level.getStructureTemplateManager();
        String location = GarrisonMod.MOD_ID + ":village/" + style + "/" + type;
        var processors = level.registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST)
                .getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, Identifier.parse(VillagePieces.processorsFor(style, type))));
        StructurePoolElement element = StructurePoolElement.legacy(location, processors).apply(StructureTemplatePool.Projection.RIGID);
        BlockPos origin = helper.absolutePos(new BlockPos(n % 7, 48 + (n / 7) % 5, (n / 35) % 7));
        Rotation rotation = Rotation.values()[n % 4];
        BoundingBox box = element.getBoundingBox(templates, origin, rotation);
        for (BoundingBox part : split(box.inflatedBy(1), parts))
            element.place(templates, level, level.structureManager(), level.getChunkSource().getGenerator(), origin, origin, rotation,
                    part, RandomSource.create(origin.asLong()), LiquidSettings.APPLY_WATERLOGGING, false);
        return new Placed(style + "/" + type + " #" + n, style, box, templates.getOrEmpty(Identifier.parse(location)));
    }

    /** Disjoint parts covering {@code box}: 1, 2 (split along x) or 4 (quadrants), like separate chunk boxes. */
    private static List<BoundingBox> split(BoundingBox box, int parts) {
        if (parts <= 1) return List.of(box);
        int midX = (box.minX() + box.maxX()) / 2, midZ = (box.minZ() + box.maxZ()) / 2;
        if (parts == 2) return List.of(
                new BoundingBox(box.minX(), box.minY(), box.minZ(), midX, box.maxY(), box.maxZ()),
                new BoundingBox(midX + 1, box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()));
        return List.of(
                new BoundingBox(box.minX(), box.minY(), box.minZ(), midX, box.maxY(), midZ),
                new BoundingBox(midX + 1, box.minY(), box.minZ(), box.maxX(), box.maxY(), midZ),
                new BoundingBox(box.minX(), box.minY(), midZ + 1, midX, box.maxY(), box.maxZ()),
                new BoundingBox(midX + 1, box.minY(), midZ + 1, box.maxX(), box.maxY(), box.maxZ()));
    }

    /**
     * Removes the building and every entity in it without drops or side effects. All of them: a cushion left without its block
     * drops as an item some seconds later, in the way of the tests next to this one.
     */
    private static void remove(ServerLevel level, Placed placed) {
        BoundingBox box = placed.box().inflatedBy(1);
        for (Entity e : level.getEntities((Entity) null, AABB.of(box).inflate(2),
                e -> !(e instanceof net.minecraft.world.entity.player.Player))) e.discard();
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
            if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), flags);
    }

    private static Iterable<BlockPos> blocks(Placed placed) {
        BoundingBox b = placed.box();
        return BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
    }

    private static List<ArmorStand> stands(ServerLevel level, Placed placed) {
        return level.getEntitiesOfClass(ArmorStand.class, AABB.of(placed.box()).inflate(1));
    }

    private static List<ItemStack> items(ServerLevel level, BlockPos pos) {
        List<ItemStack> out = new ArrayList<>();
        if (level.getBlockEntity(pos) instanceof Container c)
            for (int i = 0; i < c.getContainerSize(); i++) out.add(c.getItem(i));
        return out;
    }

    private static String describe(ItemStack stack) {
        return stack.isEmpty() ? "-" : BuiltInRegistries.ITEM.getKey(stack.getItem()) + "x" + stack.getCount() + stack.getComponentsPatch();
    }

    /** Coloured beds: both halves alike, one colour per building, 50% recoloured out of the style palette. Guards: one per marker. */
    private static void bedHalves(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        int recoloured = 0, kept = 0, n = 0;
        for (String style : STYLES) for (String type : templateNames(style, List.of("barracks", "guard_tower"))) for (int k = 0; k < 4; k++) {
            Placed p = place(helper, style, type, n++, k % 2 == 0 ? 4 : 2);
            try {
                Set<String> original = BuildingDecorProcessor.templateBeds(p.template());
                int strawInTemplate = p.template().filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.STRAW_BED).size();
                Set<String> colours = new HashSet<>();
                int straw = 0;
                for (BlockPos pos : blocks(p)) {
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.STRAW_BED)) { straw++; continue; }
                    if (!(state.getBlock() instanceof BedBlock bed)) continue;
                    colours.add(bed.getColor().getName());
                    if (state.getValue(BedBlock.PART) == BedPart.FOOT) {
                        BlockState head = level.getBlockState(pos.relative(state.getValue(BedBlock.FACING)));
                        if (!head.is(state.getBlock()) || head.getValue(BedBlock.PART) != BedPart.HEAD)
                            problems.add(p.name() + ": bed at " + pos.toShortString() + " has head " + head);
                    }
                }
                if (straw != strawInTemplate) problems.add(p.name() + ": " + straw + " straw bed blocks, template has " + strawInTemplate);
                if (original.isEmpty()) {
                    if (!colours.isEmpty()) problems.add(p.name() + ": coloured beds " + colours + " but the template has none");
                } else if (colours.size() != 1) {
                    problems.add(p.name() + ": bed colours " + colours);
                } else {
                    String colour = colours.iterator().next();
                    if (original.contains(colour)) kept++;
                    else if (BuildingDecor.BED_PALETTE.get(style).contains(colour)) recoloured++;
                    else problems.add(p.name() + ": bed colour " + colour + " is not in the " + style + " palette");
                }
                int guards = level.getEntitiesOfClass(Guard.class, AABB.of(p.box()).inflate(1)).size();
                int wanted = GuardSpawns.markerCount(p.template());
                if (guards != wanted) problems.add(p.name() + ": " + guards + " guards, needs " + wanted);
            } finally {
                remove(level, p);
            }
        }
        if (recoloured == 0 || kept == 0) problems.add("recoloured " + recoloured + ", kept " + kept + ": needs both");
        helper.assertTrue(problems.isEmpty(), "bed decor: " + String.join("; ", problems));
        helper.succeed();
    }

    /** Cushions have the colour of the coloured beds in their building, whether recoloured or not; without coloured beds they keep theirs. */
    private static void cushionColours(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Set<String> snowyColours = new HashSet<>();
        Map<String, Integer> buildings = Map.of("snowy/barracks_1", 24, "savanna/armoury", 4, "plains/stable", 4);
        Map<String, String> fixed = Map.of("savanna/armoury", "red", "plains/stable", "gray");
        Map<String, Integer> perBuilding = Map.of("snowy/barracks_1", 2, "savanna/armoury", 1, "plains/stable", 1);
        for (String building : buildings.keySet()) for (int n = 0; n < buildings.get(building); n++) {
            String[] sp = building.split("/");
            Placed p = place(helper, sp[0], sp[1], n, n % 2 == 0 ? 4 : 1);
            try {
                Set<String> wanted = new HashSet<>();
                if (fixed.containsKey(building)) wanted.add(fixed.get(building));
                else for (BlockPos pos : blocks(p))
                    if (level.getBlockState(pos).getBlock() instanceof BedBlock bed) wanted.add(bed.getColor().getName());
                var cushions = level.getEntitiesOfClass(net.minecraft.world.entity.decoration.Cushion.class, AABB.of(p.box()).inflate(1));
                if (cushions.size() != perBuilding.get(building)) problems.add(p.name() + ": " + cushions.size() + " cushions");
                for (var cushion : cushions) {
                    String colour = cushion.getColor().getName();
                    if (!wanted.equals(Set.of(colour))) problems.add(p.name() + ": cushion is " + colour + ", needs " + wanted);
                    if (!fixed.containsKey(building)) snowyColours.add(colour);
                }
            } finally {
                remove(level, p);
            }
        }
        if (!snowyColours.contains("white") || snowyColours.size() < 2) problems.add("snowy cushions were only " + snowyColours + ", needs kept and recoloured ones");
        helper.assertTrue(problems.isEmpty(), "cushion colours: " + String.join("; ", problems.stream().limit(20).toList()));
        helper.succeed();
    }

    /** Every chiseled bookshelf's slot_N_occupied equals its filled slots; only single books of #bookshelf_books. */
    private static void bookshelfStates(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        int shelves = 0, withBooks = 0, n = 0;
        for (String building : List.of("plains/guard_tower_1", "plains/guard_tower_2", "savanna/guard_tower", "taiga/barracks_1", "plains/barracks")) for (int k = 0; k < 8; k++) {
            String[] sp = building.split("/");
            Placed p = place(helper, sp[0], sp[1], n++, 4);
            try {
                for (BlockPos pos : blocks(p)) {
                    BlockState state = level.getBlockState(pos);
                    if (!(state.getBlock() instanceof ChiseledBookShelfBlock)) continue;
                    shelves++;
                    List<ItemStack> items = items(level, pos);
                    if (items.size() != 6) { problems.add(p.name() + " " + pos.toShortString() + ": " + items.size() + " slots"); continue; }
                    boolean any = false;
                    for (int i = 0; i < 6; i++) {
                        ItemStack stack = items.get(i);
                        boolean occupied = state.getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(i));
                        if (occupied == stack.isEmpty())
                            problems.add(p.name() + " " + pos.toShortString() + ": slot " + i + " occupied=" + occupied + " but holds " + describe(stack));
                        if (!stack.isEmpty()) {
                            any = true;
                            if (!stack.is(ItemTags.BOOKSHELF_BOOKS) || stack.getCount() != 1)
                                problems.add(p.name() + " " + pos.toShortString() + ": slot " + i + " holds " + describe(stack));
                        }
                    }
                    if (any) withBooks++;
                }
            } finally {
                remove(level, p);
            }
        }
        if (shelves < 24 + 16) problems.add("only " + shelves + " chiseled bookshelves placed");
        if (withBooks == 0) problems.add("no chiseled bookshelf got books");
        helper.assertTrue(problems.isEmpty(), "bookshelf decor: " + String.join("; ", problems));
        helper.succeed();
    }

    /** Beds, shelves, bookshelves and stand gear of one placement, as text. */
    private static String snapshot(ServerLevel level, Placed p) {
        StringBuilder out = new StringBuilder();
        for (BlockPos pos : blocks(p)) {
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();
            if (!(block instanceof BedBlock || block instanceof ShelfBlock || block instanceof ChiseledBookShelfBlock)) continue;
            out.append(pos.toShortString()).append(' ').append(state).append(' ');
            for (ItemStack stack : items(level, pos)) out.append(describe(stack)).append(',');
            out.append('\n');
        }
        List<String> stands = new ArrayList<>();
        for (ArmorStand stand : stands(level, p)) {
            StringBuilder s = new StringBuilder("stand " + stand.blockPosition().toShortString());
            for (EquipmentSlot slot : EquipmentSlot.values()) s.append(' ').append(slot.getName()).append('=').append(describe(stand.getItemBySlot(slot)));
            stands.add(s.toString());
        }
        stands.sort(null);
        stands.forEach(s -> out.append(s).append('\n'));
        return out.toString();
    }

    /** The same origin gives the same decor, however the piece is cut into chunk boxes. */
    private static void deterministic(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        int n = 0;
        boolean anyItems = false;
        for (String building : List.of("plains/armoury", "savanna/barracks_1", "plains/guard_tower_1", "plains/guard_tower_2", "snowy/barracks_1", "desert/armoury")) {
            String[] sp = building.split("/");
            for (int k = 0; k < 2; k++, n++) {
                Placed first = place(helper, sp[0], sp[1], n, 4);
                String a = snapshot(level, first);
                remove(level, first);
                Placed second = place(helper, sp[0], sp[1], n, 1);
                String b = snapshot(level, second);
                remove(level, second);
                if (!a.equals(b)) problems.add(first.name() + " differs:\n" + a + "---\n" + b);
                if (a.contains("minecraft:")) anyItems = true;
            }
        }
        if (!anyItems) problems.add("no placement rolled any item");
        helper.assertTrue(problems.isEmpty(), "decor determinism: " + String.join("; ", problems));
        helper.succeed();
    }

    private static final Set<Item> FISH = Set.of(Items.COD, Items.SALMON, Items.COOKED_COD, Items.COOKED_SALMON);

    /** Snowy barracks shelves hold fish only, armoury shelves no food; both in placed buildings and in 50 table rolls. */
    private static void shelfContents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        int fishShelves = 0, emptySlots = 0, armouryItems = 0, groundShelves = 0, loftShelves = 0, n = 0;
        for (int k = 0; k < 6; k++) {
            Placed p = place(helper, "snowy", "barracks_1", n++, 4);
            try {
                for (BlockPos pos : blocks(p)) {
                    if (!(level.getBlockState(pos).getBlock() instanceof ShelfBlock)) continue;
                    boolean ground = BuildingDecor.shelfStaysEmpty("snowy", "barracks", pos.getY() - p.box().minY());
                    if (ground) groundShelves++; else loftShelves++;
                    boolean any = false;
                    for (ItemStack stack : items(level, pos)) {
                        if (stack.isEmpty()) { emptySlots++; continue; }
                        any = true;
                        if (ground) problems.add(p.name() + " ground floor shelf " + pos.toShortString() + " holds " + describe(stack));
                        else if (!FISH.contains(stack.getItem())) problems.add(p.name() + " shelf " + pos.toShortString() + ": " + describe(stack));
                    }
                    if (any) fishShelves++;
                }
            } finally {
                remove(level, p);
            }
        }
        int seats = 0;
        for (String style : STYLES) for (int k = 0; k < (style.equals("savanna") ? 6 : 2); k++) {
            Placed p = place(helper, style, templateNames(style, List.of("armoury")).get(0), n++, 2);
            try {
                for (BlockPos pos : blocks(p)) {
                    if (!(level.getBlockState(pos).getBlock() instanceof ShelfBlock)) continue;
                    boolean seat = !level.getEntitiesOfClass(net.minecraft.world.entity.decoration.Cushion.class, new net.minecraft.world.phys.AABB(pos)).isEmpty();
                    if (seat) seats++;
                    for (ItemStack stack : items(level, pos)) {
                        if (stack.isEmpty()) continue;
                        armouryItems++;
                        if (seat) problems.add(p.name() + " shelf under the cushion holds " + describe(stack));
                        if (stack.has(DataComponents.FOOD) || stack.is(Items.TORCH))
                            problems.add(p.name() + " shelf " + pos.toShortString() + ": " + describe(stack));
                    }
                }
            } finally {
                remove(level, p);
            }
        }
        if (groundShelves != 6 || loftShelves != 24) problems.add("snowy barracks shelves: " + groundShelves + " ground floor (6 expected), " + loftShelves + " loft (24 expected)");
        if (fishShelves == 0) problems.add("no snowy barracks shelf got fish");
        if (emptySlots == 0) problems.add("no empty snowy barracks shelf slot");
        if (seats != 6) problems.add("shelves under a cushion: " + seats + " (6 expected)");
        if (armouryItems == 0) problems.add("no armoury shelf got anything");

        MinecraftServer server = level.getServer();
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST);
        LootTable snowy = server.reloadableRegistries().getLootTable(BuildingDecorProcessor.shelfTable("snowy", "barracks"));
        LootTable armoury = server.reloadableRegistries().getLootTable(BuildingDecorProcessor.shelfTable("plains", "armoury"));
        for (int i = 0; i < ROLLS; i++) {
            for (ItemStack stack : snowy.getRandomItems(params, RandomSource.create(i)))
                if (!FISH.contains(stack.getItem())) problems.add("barracks_snowy rolled " + describe(stack));
            for (ItemStack stack : armoury.getRandomItems(params, RandomSource.create(i)))
                if (stack.has(DataComponents.FOOD)) problems.add("armoury rolled " + describe(stack));
        }
        helper.assertTrue(problems.isEmpty(), "shelf decor: " + String.join("; ", problems));
        helper.succeed();
    }

    private static final net.minecraft.world.level.block.Block GREEN_WOOL = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("green_wool"));
    /** The block a cobblestone, stairs or wall block of the tower template may be after its processor list, by template block. */
    private static final Map<net.minecraft.world.level.block.Block, Set<net.minecraft.world.level.block.Block>> TOWER_2_REPLACEMENTS = Map.of(
            Blocks.COBBLESTONE, Set.of(Blocks.COBBLESTONE, Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.ANDESITE),
            Blocks.COBBLESTONE_STAIRS, Set.of(Blocks.COBBLESTONE_STAIRS, Blocks.STONE_BRICK_STAIRS, Blocks.ANDESITE_STAIRS),
            Blocks.COBBLESTONE_WALL, Set.of(Blocks.COBBLESTONE_WALL, Blocks.STONE_BRICK_WALL, Blocks.ANDESITE_WALL));

    /**
     * The second plains guard tower, placed 16 times: no green wool is left; every former cobblestone, stairs and wall block
     * is one of its allowed replacements, and stairs and walls keep their block state; some mushrooms are gone (and some stay);
     * its shelves hold only items of the guard tower shelf table; it has 2 guard markers.
     */
    private static void plainsGuardTower2(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        var mushroom = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("shelf_mushroom"));
        LootTable shelfTable = level.getServer().reloadableRegistries().getLootTable(key(GarrisonMod.MOD_ID + ":shelves/village/guard_tower"));
        LootParams params = new LootParams.Builder(level).create(LootContextParamSets.EMPTY);
        Set<Item> allowed = new HashSet<>();
        for (int i = 0; i < 400; i++) for (ItemStack s : shelfTable.getRandomItems(params, RandomSource.create(i))) allowed.add(s.getItem());
        if (allowed.isEmpty()) problems.add("the guard tower shelf table gave nothing");
        int tries = 16, mushroomsInTemplate = 0, mushroomsKept = 0, shelfItems = 0;
        Map<net.minecraft.world.level.block.Block, Set<net.minecraft.world.level.block.Block>> seen = new java.util.HashMap<>();
        for (int n = 0; n < tries; n++) {
            Placed p = place(helper, "plains", "guard_tower_2", n, n % 3 == 0 ? 1 : 4);
            Rotation rotation = Rotation.values()[n % 4];
            try {
                var settings = new StructurePlaceSettings().setRotation(rotation);
                // filterBlocks with the placement origin as pivot gives the world positions of the template blocks
                BlockPos pivot = helper.absolutePos(new BlockPos(n % 7, 48 + (n / 7) % 5, (n / 35) % 7));
                for (BlockPos pos : blocks(p)) {
                    BlockState state = level.getBlockState(pos);
                    if (state.is(GREEN_WOOL)) problems.add(p.name() + ": green wool at " + pos.toShortString());
                    if (state.getBlock() instanceof ShelfBlock) {
                        for (ItemStack stack : items(level, pos)) {
                            if (stack.isEmpty()) continue;
                            shelfItems++;
                            if (!allowed.contains(stack.getItem())) problems.add(p.name() + ": shelf " + pos.toShortString() + " holds " + describe(stack));
                        }
                    }
                }
                for (var replaced : TOWER_2_REPLACEMENTS.entrySet()) {
                    for (var info : p.template().filterBlocks(pivot, settings, replaced.getKey())) {
                        BlockState got = level.getBlockState(info.pos());
                        if (!replaced.getValue().contains(got.getBlock())) { problems.add(p.name() + ": " + describe(info.pos(), got) + " replaces " + replaced.getKey()); continue; }
                        seen.computeIfAbsent(replaced.getKey(), k -> new HashSet<>()).add(got.getBlock());
                        for (var property : info.state().getProperties()) {
                            if (!got.hasProperty(property)) { problems.add(p.name() + ": " + describe(info.pos(), got) + " lost " + property.getName()); continue; }
                            if (property.getName().equals("facing")) continue; // rotation is tested by the tolerant check below
                            if (!got.getValue(property).equals(info.state().getValue(property)))
                                problems.add(p.name() + ": " + describe(info.pos(), got) + " changed " + property.getName());
                        }
                        if (info.state().hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)) {
                            var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
                            if (got.getValue(facing) != info.state().getValue(facing) && got.getValue(facing) != rotation.rotate(info.state().getValue(facing)))
                                problems.add(p.name() + ": " + describe(info.pos(), got) + " turned");
                        }
                    }
                }
                for (var info : p.template().filterBlocks(pivot, settings, mushroom)) {
                    mushroomsInTemplate++;
                    if (level.getBlockState(info.pos()).is(mushroom)) mushroomsKept++;
                    else if (!level.getBlockState(info.pos()).isAir()) problems.add(p.name() + ": mushroom turned into " + describe(info.pos(), level.getBlockState(info.pos())));
                }
                int guards = (int) p.template().filterBlocks(pivot, settings, Blocks.STRUCTURE_BLOCK).stream()
                        .filter(b -> b.nbt() != null && GuardSpawns.MARKER.equals(b.nbt().getStringOr("metadata", ""))).count();
                if (guards != 2) problems.add(p.name() + " has " + guards + " guard markers, needs 2");
            } finally {
                remove(level, p);
            }
        }
        if (!seen.getOrDefault(Blocks.COBBLESTONE, Set.of()).containsAll(TOWER_2_REPLACEMENTS.get(Blocks.COBBLESTONE)))
            problems.add("over " + tries + " towers cobblestone never became all of " + TOWER_2_REPLACEMENTS.get(Blocks.COBBLESTONE) + ", only " + seen.get(Blocks.COBBLESTONE));
        if (mushroomsInTemplate == 0 || mushroomsKept == mushroomsInTemplate)
            problems.add(mushroomsKept + " of " + mushroomsInTemplate + " mushrooms kept, some should go");
        helper.assertTrue(problems.isEmpty(), "plains guard tower 2: " + String.join("; ", problems.stream().limit(20).toList()));
        helper.succeed();
    }

    /**
     * The savanna guard tower, placed 8 times in all rotations: every template block is placed as it was built (the tower has no
     * replacements), except the coloured bed; two guards; chest, barrels and pots have their loot table and the barrels
     * roll items but never a lantern.
     */
    private static void savannaGuardTower1(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST);
        Map<Block, String> tables = Map.of(Blocks.CHEST, "chests/village/savanna/guard_tower",
                Blocks.BARREL, "barrels/village/savanna/guard_tower", Blocks.DECORATED_POT, "pots/village/decorated_pot");
        Map<Block, Integer> wanted = Map.of(Blocks.CHEST, 1, Blocks.BARREL, 3, Blocks.DECORATED_POT, 2,
                Blocks.ACACIA_LOG, 93, Blocks.MUD_BRICKS, 8, Blocks.LADDER, 6);
        for (int n = 0; n < 8; n++) {
            Placed p = place(helper, "savanna", "guard_tower_1", n, n % 3 == 0 ? 1 : 4);
            try {
                Map<Block, Integer> found = new java.util.HashMap<>();
                for (BlockPos pos : blocks(p)) {
                    Block block = level.getBlockState(pos).getBlock();
                    if (wanted.containsKey(block)) found.merge(block, 1, Integer::sum);
                    if (block == Blocks.JIGSAW || block == Blocks.STRUCTURE_BLOCK) problems.add(p.name() + ": " + describe(pos, level.getBlockState(pos)) + " is left");
                    String table = tables.get(block);
                    if (table == null) continue;
                    var loot = level.getBlockEntity(pos) instanceof net.minecraft.world.RandomizableContainer c ? c.getLootTable() : null;
                    if (loot == null || !loot.identifier().toString().equals(GarrisonMod.MOD_ID + ":" + table))
                        problems.add(p.name() + ": " + describe(pos, level.getBlockState(pos)) + " has loot table " + loot);
                }
                if (!found.equals(wanted)) problems.add(p.name() + ": blocks " + found + ", needs " + wanted);
                int guards = level.getEntitiesOfClass(Guard.class, AABB.of(p.box()).inflate(1)).size();
                if (guards != 2) problems.add(p.name() + ": " + guards + " guards, needs 2");
            } finally {
                remove(level, p);
            }
        }
        for (String style : STYLES) {
            LootTable barrel = level.getServer().reloadableRegistries().getLootTable(key(GarrisonMod.MOD_ID + ":barrels/village/" + style + "/guard_tower"));
            int items = 0;
            for (int i = 0; i < 400; i++) for (ItemStack stack : barrel.getRandomItems(params, RandomSource.create(i * 7919L))) {
                items++;
                if (stack.is(Items.LANTERN)) problems.add(style + " guard tower barrel rolled a lantern");
            }
            if (items == 0) problems.add(style + " guard tower barrel rolled nothing");
        }
        helper.assertTrue(problems.isEmpty(), "savanna guard tower 1: " + String.join("; ", problems.stream().limit(20).toList()));
        helper.succeed();
    }

    /**
     * The savanna barracks on stilts, placed 48 times in all rotations: every template block is placed as it was built, except the
     * coloured beds and the cobwebs, which turn to air half the time (some placements keep a cobweb, some lose one); no jigsaw or
     * structure block is left; chests and pots have their loot table; two guards.
     */
    private static void savannaBarracks1(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        Map<Block, String> tables = Map.of(Blocks.CHEST, "chests/village/savanna/barracks", Blocks.DECORATED_POT, "pots/village/decorated_pot");
        // the entrance jigsaw becomes a mud brick stairs: 6 in the template plus 1
        Map<Block, Integer> wanted = Map.of(Blocks.CHEST, 2, Blocks.DECORATED_POT, 3, Blocks.ACACIA_PLANKS, 112, Blocks.ACACIA_LOG, 73,
                Blocks.MUD_BRICKS, 3, Blocks.MUD_BRICK_STAIRS, 7, Blocks.ACACIA_SHELF, 2, Blocks.ACACIA_FENCE, 28);
        int websKept = 0, webSpots = 0, samples = 48;
        for (int n = 0; n < samples; n++) {
            Placed p = place(helper, "savanna", "barracks_1", n, n % 3 == 0 ? 1 : 4);
            try {
                Map<Block, Integer> found = new java.util.HashMap<>();
                int solid = 0, webs = 0, barrels = 0;
                for (BlockPos pos : blocks(p)) {
                    BlockState state = level.getBlockState(pos);
                    Block block = state.getBlock();
                    if (!state.isAir()) solid++;
                    if (wanted.containsKey(block)) found.merge(block, 1, Integer::sum);
                    if (block == Blocks.COBWEB) webs++;
                    if (block == Blocks.BARREL) barrels++;
                    if (block == Blocks.JIGSAW || block == Blocks.STRUCTURE_BLOCK) problems.add(p.name() + ": " + describe(pos, state) + " is left");
                    String table = tables.get(block);
                    if (table == null) continue;
                    var loot = level.getBlockEntity(pos) instanceof net.minecraft.world.RandomizableContainer c ? c.getLootTable() : null;
                    if (loot == null || !loot.identifier().toString().equals(GarrisonMod.MOD_ID + ":" + table))
                        problems.add(p.name() + ": " + describe(pos, state) + " has loot table " + loot);
                }
                if (!found.equals(wanted)) problems.add(p.name() + ": blocks " + found + ", needs " + wanted);
                if (barrels != 0) problems.add(p.name() + ": " + barrels + " barrels");
                if (webs > 3) problems.add(p.name() + ": " + webs + " cobwebs");
                // 343 blocks in the template that are not air, minus 2 structure blocks and 3 cobwebs, plus the cobwebs that stayed
                if (solid != 343 - 2 - 3 + webs) problems.add(p.name() + ": " + solid + " blocks that are not air, needs " + (338 + webs));
                websKept += webs;
                webSpots += 3;
                int guards = level.getEntitiesOfClass(Guard.class, AABB.of(p.box()).inflate(1)).size();
                if (guards != 2) problems.add(p.name() + ": " + guards + " guards, needs 2");
            } finally {
                remove(level, p);
            }
        }
        if (websKept == 0) problems.add("no cobweb ever stayed (" + webSpots + " places)");
        if (websKept == webSpots) problems.add("no cobweb ever turned to air (" + webSpots + " places)");
        helper.assertTrue(problems.isEmpty(), "savanna barracks 1: " + String.join("; ", problems.stream().limit(20).toList()));
        helper.succeed();
    }

    /**
     * The taiga barracks_1, placed 24 times in all rotations: containers keep their loot table, no jigsaw or structure block is
     * left, two guards, beds are purple or blue, the two bed-head shelves (template y >= 4) never hold items, the ground
     * floor shelves do in some placements.
     */
    private static void taigaBarracks1(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        int lowerShelves = 0, lowerWithItems = 0, upperShelves = 0, beds = 0;
        for (int n = 0; n < 24; n++) {
            Placed p = place(helper, "taiga", "barracks_1", n, n % 3 == 0 ? 1 : 4);
            try {
                for (BlockPos pos : blocks(p)) {
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.JIGSAW) || state.is(Blocks.STRUCTURE_BLOCK)) problems.add(p.name() + ": " + describe(pos, state) + " is left");
                    if (state.getBlock() instanceof BedBlock bed) {
                        beds++;
                        if (bed.getColor() != net.minecraft.world.item.DyeColor.PURPLE && bed.getColor() != net.minecraft.world.item.DyeColor.BLUE)
                            problems.add(p.name() + ": bed " + describe(pos, state));
                    }
                    if (state.is(Blocks.CHEST)) {
                        var loot = level.getBlockEntity(pos) instanceof RandomizableContainer c ? c.getLootTable() : null;
                        if (loot == null || !loot.identifier().toString().equals(GarrisonMod.MOD_ID + ":chests/village/taiga/barracks"))
                            problems.add(p.name() + ": chest " + pos.toShortString() + " has loot table " + loot);
                    }
                    if (state.is(Blocks.BARREL) || state.is(Blocks.DECORATED_POT)) problems.add(p.name() + ": unexpected " + describe(pos, state));
                    if (state.getBlock() instanceof ShelfBlock) {
                        boolean upper = BuildingDecor.shelfStaysEmpty("taiga", "barracks", pos.getY() - p.box().minY());
                        boolean any = items(level, pos).stream().anyMatch(stack -> !stack.isEmpty());
                        if (upper) {
                            upperShelves++;
                            if (any) problems.add(p.name() + ": bed shelf " + pos.toShortString() + " holds items");
                        } else {
                            lowerShelves++;
                            if (any) lowerWithItems++;
                        }
                    }
                }
                int guards = level.getEntitiesOfClass(Guard.class, AABB.of(p.box()).inflate(1)).size();
                if (guards != 2) problems.add(p.name() + ": " + guards + " guards, needs 2");
            } finally {
                remove(level, p);
            }
        }
        if (upperShelves != 48) problems.add(upperShelves + " bed shelves placed, needs 48");
        if (lowerShelves != 96) problems.add(lowerShelves + " ground floor shelves placed, needs 96");
        if (lowerWithItems == 0) problems.add("no ground floor shelf got anything");
        if (beds == 0) problems.add("no bed placed");
        helper.assertTrue(problems.isEmpty(), "taiga barracks 1: " + String.join("; ", problems.stream().limit(20).toList()));
        helper.succeed();
    }

    /**
     * The taiga armoury_1, placed 12 times in all rotations: chest and barrel keep their loot tables, no jigsaw or structure block
     * is left, two guards, three armour stands, and the shelves get items in some placements. Its villagers are covered by
     * ArmouryVillagerGameTests, which places the armoury of every style.
     */
    private static void taigaArmoury1(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        int shelves = 0, shelvesWithItems = 0;
        for (int n = 0; n < 12; n++) {
            Placed p = place(helper, "taiga", "armoury_1", n, n % 3 == 0 ? 1 : 4);
            try {
                int chests = 0, barrels = 0;
                for (BlockPos pos : blocks(p)) {
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.JIGSAW) || state.is(Blocks.STRUCTURE_BLOCK)) problems.add(p.name() + ": " + describe(pos, state) + " is left");
                    boolean chest = state.is(Blocks.CHEST), barrel = state.is(Blocks.BARREL);
                    if (chest || barrel) {
                        if (chest) chests++; else barrels++;
                        String table = chest ? "chests/village/taiga/armoury" : "barrels/village/taiga/armoury";
                        var loot = level.getBlockEntity(pos) instanceof RandomizableContainer c ? c.getLootTable() : null;
                        if (loot == null || !loot.identifier().toString().equals(GarrisonMod.MOD_ID + ":" + table))
                            problems.add(p.name() + ": " + describe(pos, state) + " has loot table " + loot);
                    }
                    if (state.getBlock() instanceof ShelfBlock) {
                        shelves++;
                        if (items(level, pos).stream().anyMatch(stack -> !stack.isEmpty())) shelvesWithItems++;
                    }
                }
                if (chests != 1 || barrels != 1) problems.add(p.name() + ": " + chests + " chests and " + barrels + " barrels, needs 1 each");
                int guards = level.getEntitiesOfClass(Guard.class, AABB.of(p.box()).inflate(1)).size();
                if (guards != 2) problems.add(p.name() + ": " + guards + " guards, needs 2");
                if (stands(level, p).size() != 3) problems.add(p.name() + ": " + stands(level, p).size() + " armour stands, needs 3");
            } finally {
                remove(level, p);
            }
        }
        if (shelves != 36) problems.add(shelves + " shelves placed, needs 36");
        if (shelvesWithItems == 0) problems.add("no shelf got anything");
        helper.assertTrue(problems.isEmpty(), "taiga armoury 1: " + String.join("; ", problems.stream().limit(20).toList()));
        helper.succeed();
    }

    private static String describe(BlockPos pos, BlockState state) {
        return pos.toShortString() + " " + state;
    }

    private static final Set<Item> PLAINS_BARRACKS_SHELF_ITEMS = Set.of(Items.BREAD, Items.GOLDEN_APPLE, Items.POTION);

    /**
     * The plains barracks: no green wool is left, the shelves on the second floor (template y >= 4) are empty, the ground
     * floor shelves hold only bread, golden apples and potions, both chests keep their loot table and roll items, both chiseled
     * bookshelves hold books that match their slot_N_occupied states.
     */
    private static void plainsBarracks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST);
        LootTable chestTable = level.getServer().reloadableRegistries().getLootTable(key(GarrisonMod.MOD_ID + ":chests/village/plains/barracks"));
        int lowerShelves = 0, shelvesWithItems = 0, items = 0, chests = 0, chestsWithLoot = 0, bookshelves = 0, bookshelvesWithBooks = 0;
        for (int n = 0; n < 12; n++) {
            Placed p = place(helper, "plains", "barracks", n, n % 3 == 0 ? 1 : 4);
            try {
                for (BlockPos pos : blocks(p)) {
                    BlockState state = level.getBlockState(pos);
                    if (state.is(GREEN_WOOL)) problems.add(p.name() + ": green wool at " + pos.toShortString());
                    int templateY = pos.getY() - p.box().minY();
                    if (state.getBlock() instanceof ShelfBlock) {
                        boolean upper = BuildingDecor.shelfStaysEmpty("plains", "barracks", templateY);
                        if (!upper) lowerShelves++;
                        boolean any = false;
                        for (ItemStack stack : items(level, pos)) {
                            if (stack.isEmpty()) continue;
                            any = true;
                            items++;
                            if (upper) problems.add(p.name() + ": upper shelf " + pos.toShortString() + " holds " + describe(stack));
                            else if (!PLAINS_BARRACKS_SHELF_ITEMS.contains(stack.getItem()) || stack.getCount() != 1)
                                problems.add(p.name() + ": shelf " + pos.toShortString() + " holds " + describe(stack));
                        }
                        if (any) shelvesWithItems++;
                    } else if (state.getBlock() instanceof ChiseledBookShelfBlock) {
                        bookshelves++;
                        List<ItemStack> books = items(level, pos);
                        boolean any = false;
                        for (int i = 0; i < Math.min(6, books.size()); i++) {
                            boolean occupied = state.getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(i));
                            if (occupied == books.get(i).isEmpty())
                                problems.add(p.name() + ": bookshelf " + pos.toShortString() + " slot " + i + " occupied=" + occupied + " holds " + describe(books.get(i)));
                            if (!books.get(i).isEmpty()) any = true;
                        }
                        if (books.size() != 6) problems.add(p.name() + ": bookshelf " + pos.toShortString() + " has " + books.size() + " slots");
                        if (any) bookshelvesWithBooks++;
                    } else if (state.is(Blocks.CHEST)) {
                        chests++;
                        if (level.getBlockEntity(pos) instanceof RandomizableContainer c
                                && c.getLootTable() != null && c.getLootTable().identifier().toString().equals(GarrisonMod.MOD_ID + ":chests/village/plains/barracks")) {
                            if (!chestTable.getRandomItems(params, RandomSource.create(pos.asLong() + n)).isEmpty()) chestsWithLoot++;
                        } else problems.add(p.name() + ": chest " + pos.toShortString() + " lost its loot table");
                    }
                }
            } finally {
                remove(level, p);
            }
        }
        if (lowerShelves != 36) problems.add(lowerShelves + " ground floor shelves placed, needs 36");
        if (shelvesWithItems == 0) problems.add("no ground floor shelf got anything");
        if (items == 0) problems.add("no shelf item at all");
        if (chests != 24 || chestsWithLoot < 12) problems.add(chests + " chests, only " + chestsWithLoot + " rolled items");
        if (bookshelves != 24 || bookshelvesWithBooks == 0) problems.add(bookshelves + " chiseled bookshelves, " + bookshelvesWithBooks + " with books");
        helper.assertTrue(problems.isEmpty(), "plains barracks: " + String.join("; ", problems));
        helper.succeed();
    }

    /** The desert barracks: some of the sand becomes sandstone, pots keep their sherds and roll the pot loot. */
    private static void desertBarracks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        int sand = 0, sandInTemplate = 0, filledPots = 0, pots = 0, sherds = 0;
        for (int n = 0; n < 16; n++) {
            Placed p = place(helper, "desert", "barracks", n, 4);
            try {
                var settings = new StructurePlaceSettings();
                sandInTemplate += p.template().filterBlocks(BlockPos.ZERO, settings, Blocks.SAND).size();
                int potsHere = 0;
                for (BlockPos pos : blocks(p)) {
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.SAND)) sand++;
                    if (state.is(Blocks.JIGSAW) || state.is(Blocks.STRUCTURE_BLOCK)) problems.add(p.name() + ": " + state + " left");
                    if (!(level.getBlockEntity(pos) instanceof DecoratedPotBlockEntity pot)) continue;
                    potsHere++;
                    if (pot.getLootTable() == null) problems.add(p.name() + ": pot without loot table at " + pos.toShortString());
                    if (!pot.getDecorations().equals(PotDecorations.EMPTY)) sherds++;
                    if (!pot.getTheItem().isEmpty()) filledPots++; // unpacks the loot table
                }
                if (potsHere != p.template().filterBlocks(BlockPos.ZERO, settings, Blocks.DECORATED_POT).size())
                    problems.add(p.name() + ": " + potsHere + " pots");
                pots += potsHere;
            } finally {
                remove(level, p);
            }
        }
        int changed = sandInTemplate - sand;
        if (sandInTemplate == 0 || changed < sandInTemplate * 0.05 || changed > sandInTemplate * 0.15)
            problems.add(changed + " of " + sandInTemplate + " sand blocks changed, expected about 10%");
        if (filledPots == 0 || filledPots == pots) problems.add(filledPots + " of " + pots + " pots have loot, expected about half");
        if (sherds == 0) problems.add("no pot kept its sherds");
        helper.assertTrue(problems.isEmpty(), "desert barracks: " + String.join("; ", problems));
        helper.succeed();
    }

    /** Plains armoury stands: 2 per building, each piece in its own slot, some with gear and some slots empty. */
    private static void armourStands(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        int withGear = 0, emptySlots = 0, n = 0;
        EquipmentSlot[] armour = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int k = 0; k < 8; k++) {
            Placed p = place(helper, "plains", "armoury", n++, 4);
            try {
                List<ArmorStand> stands = stands(level, p);
                if (stands.size() != 2) problems.add(p.name() + ": " + stands.size() + " armour stands, needs 2");
                for (ArmorStand stand : stands) {
                    boolean any = false;
                    for (EquipmentSlot slot : armour) {
                        ItemStack stack = stand.getItemBySlot(slot);
                        if (stack.isEmpty()) { emptySlots++; continue; }
                        any = true;
                        var equippable = stack.get(DataComponents.EQUIPPABLE);
                        if (equippable == null || equippable.slot() != slot || stack.is(Items.TORCH))
                            problems.add(p.name() + " stand " + stand.blockPosition().toShortString() + " " + slot.getName() + ": " + describe(stack));
                    }
                    if (any) withGear++;
                }
                int guards = level.getEntitiesOfClass(Guard.class, AABB.of(p.box()).inflate(1)).size();
                int wanted = GuardSpawns.markerCount(p.template());
                if (guards != wanted) problems.add(p.name() + ": " + guards + " guards, needs " + wanted);
            } finally {
                remove(level, p);
            }
        }
        if (withGear == 0) problems.add("no stand got gear");
        if (emptySlots == 0) problems.add("no stand slot stayed empty");
        helper.assertTrue(problems.isEmpty(), "armour stand decor: " + String.join("; ", problems));
        helper.succeed();
    }
}
