package io.github.linusx1402.garrison.worldgen;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.linusx1402.garrison.GarrisonMod;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.ItemStackWithSlot;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Worldgen decor of the 15 garrison buildings, appended to their place settings by {@code SinglePoolElementSettingsMixin}:
 * <ul>
 *   <li>coloured beds: per building, 50% to recolour all of them to one colour of the style's palette (never one the
 *       template already uses); straw beds stay;</li>
 *   <li>cushions: the colour of the building's coloured beds; without coloured beds they keep their own;</li>
 *   <li>shelves: items from {@code shelves/village/<kind>};</li>
 *   <li>chiseled bookshelves: books from {@code shelves/village/chiseled_bookshelf}, with {@code slot_N_occupied} matching;</li>
 *   <li>armour stands: an {@code equipment} map from {@code equipment/village/armour_stand}.</li>
 * </ul>
 * Every roll is seeded from the world seed and positions, so a building looks the same in every chunk call that places a
 * part of it (vanilla places a piece once per chunk it touches; only the blocks inside that chunk reach the processor, as
 * {@link #evaluatesEntirePieceState()} stays false). Loot is rolled like {@link GuardSpawns#applyBuildingGear}. Nothing here
 * may break world generation: every failure is logged and the block or entity is kept as it was.
 */
public record BuildingDecorProcessor(String style, String type) implements StructureProcessor {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final MapCodec<BuildingDecorProcessor> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.STRING.fieldOf("style").forGetter(BuildingDecorProcessor::style),
            Codec.STRING.fieldOf("type").forGetter(BuildingDecorProcessor::type)).apply(i, BuildingDecorProcessor::new));

    public static final int SHELF_SLOTS = 3, BOOKSHELF_SLOTS = 6;
    public static final ResourceKey<LootTable> BOOKSHELF_TABLE = table("shelves/village/chiseled_bookshelf");
    public static final ResourceKey<LootTable> STAND_TABLE = table("equipment/village/armour_stand");
    private static final String ARMOR_STAND = "minecraft:armor_stand", CUSHION = "minecraft:cushion";

    /** Bed colours each template uses (scanned once per template object). */
    private static final Map<StructureTemplate, Set<String>> TEMPLATE_BEDS = Collections.synchronizedMap(new WeakHashMap<>());

    public static ResourceKey<LootTable> table(String path) {
        return ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, path));
    }

    public static ResourceKey<LootTable> shelfTable(String style, String type) {
        return table("shelves/village/" + BuildingDecor.shelfKind(style, type));
    }

    @Override
    public MapCodec<BuildingDecorProcessor> codec() {
        return CODEC;
    }

    // ------------------------------------------------------------------ blocks

    @Override
    public StructureTemplate.@Nullable StructureBlockInfo processBlock(LevelReader level, BlockPos position, BlockPos referencePos,
            StructureTemplate.StructureBlockInfo original, StructureTemplate.StructureBlockInfo processed,
            StructurePlaceSettings settings, @Nullable StructureTemplate template) {
        if (processed == null) return null;
        Block block = processed.state().getBlock();
        if (!(block instanceof BedBlock) && !(block instanceof ShelfBlock) && !(block instanceof ChiseledBookShelfBlock)) return processed;
        try {
            long worldSeed = level instanceof WorldGenLevel w ? w.getSeed() : 0L;
            if (block instanceof BedBlock bed) return bed(processed, bed, original, template, worldSeed, position);
            ServerLevel server = level instanceof ServerLevelAccessor s ? s.getLevel() : null;
            if (server == null) return processed;
            if (block instanceof ShelfBlock) return shelf(processed, original, server, worldSeed);
            return bookshelf(processed, server, worldSeed);
        } catch (RuntimeException e) {
            LOGGER.error("Garrison building decor failed for {} at {}", processed.state(), processed.pos(), e);
            return processed;
        }
    }

    private StructureTemplate.StructureBlockInfo bed(StructureTemplate.StructureBlockInfo processed, BedBlock bed,
            StructureTemplate.StructureBlockInfo original, @Nullable StructureTemplate template, long worldSeed, BlockPos origin) {
        Set<String> current = template != null ? templateBeds(template)
                : original.state().getBlock() instanceof BedBlock b ? Set.of(b.getColor().getName()) : Set.of(bed.getColor().getName());
        Optional<String> colour = newBedColour(current, worldSeed, origin);
        if (colour.isEmpty()) return processed;
        Block newBed = bedBlock(colour.get());
        if (newBed == null || newBed == bed) return processed;
        return new StructureTemplate.StructureBlockInfo(processed.pos(), newBed.withPropertiesOf(processed.state()), processed.nbt());
    }

    /** The one colour all coloured beds of the building placed at {@code origin} change to, or empty if they stay. */
    private Optional<String> newBedColour(Set<String> current, long worldSeed, BlockPos origin) {
        List<String> palette = BuildingDecor.BED_PALETTE.get(style);
        if (palette == null) return Optional.empty();
        return BuildingDecor.bedColour(palette, current, BuildingDecor.mix(worldSeed, origin.asLong(), BuildingDecor.SALT_BED));
    }

    private static @Nullable Block bedBlock(String colour) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(colour + "_bed"))
                .filter(b -> b instanceof BedBlock).orElse(null);
    }

    /** Colours of the coloured beds in a template (straw beds are no {@link BedBlock}). */
    public static Set<String> templateBeds(StructureTemplate template) {
        Set<String> cached = TEMPLATE_BEDS.get(template);
        if (cached != null) return cached;
        Set<String> found = new HashSet<>();
        StructurePlaceSettings plain = new StructurePlaceSettings();
        for (DyeColor colour : DyeColor.values()) {
            Block b = bedBlock(colour.getName());
            if (b != null && !template.filterBlocks(BlockPos.ZERO, plain, b).isEmpty()) found.add(colour.getName());
        }
        Set<String> result = Set.copyOf(found);
        TEMPLATE_BEDS.put(template, result);
        return result;
    }

    private StructureTemplate.StructureBlockInfo shelf(StructureTemplate.StructureBlockInfo processed, StructureTemplate.StructureBlockInfo original,
            ServerLevel server, long worldSeed) {
        if (!BuildingDecor.hasShelfLoot(type)) return processed;
        // original is the block as stored in the template, so its position is template relative (rotation does not change it)
        BlockPos at = original.pos();
        if (BuildingDecor.shelfStaysEmpty(style, type, at.getY()) || BuildingDecor.isSeatShelf(style, type, at.getX(), at.getY(), at.getZ())) {
            if (processed.nbt() == null || !processed.nbt().contains("Items")) return processed;
            CompoundTag cleared = processed.nbt().copy();
            cleared.remove("Items");
            return new StructureTemplate.StructureBlockInfo(processed.pos(), processed.state(), cleared);
        }
        List<ItemStack> items = new ArrayList<>();
        for (ItemStack stack : roll(server, shelfTable(style, type), processed.pos(), BuildingDecor.mix(worldSeed, processed.pos().asLong(), BuildingDecor.SALT_SHELF)))
            if (!stack.isEmpty() && items.size() < SHELF_SLOTS) items.add(stack);
        if (items.isEmpty()) return processed;
        int[] slots = BuildingDecor.slots(SHELF_SLOTS, items.size(), BuildingDecor.mix(worldSeed, processed.pos().asLong(), BuildingDecor.SALT_SHELF, 1));
        CompoundTag nbt = processed.nbt() != null ? processed.nbt().copy() : new CompoundTag();
        nbt.put("Items", itemsTag(server, items, slots));
        return new StructureTemplate.StructureBlockInfo(processed.pos(), processed.state(), nbt);
    }

    private StructureTemplate.StructureBlockInfo bookshelf(StructureTemplate.StructureBlockInfo processed, ServerLevel server, long worldSeed) {
        List<ItemStack> books = new ArrayList<>();
        for (ItemStack stack : roll(server, BOOKSHELF_TABLE, processed.pos(), BuildingDecor.mix(worldSeed, processed.pos().asLong(), BuildingDecor.SALT_BOOKS)))
            if (!stack.isEmpty() && stack.is(ItemTags.BOOKSHELF_BOOKS) && books.size() < BOOKSHELF_SLOTS) books.add(stack.copyWithCount(1));
        int[] slots = BuildingDecor.slots(BOOKSHELF_SLOTS, books.size(), BuildingDecor.mix(worldSeed, processed.pos().asLong(), BuildingDecor.SALT_BOOKS, 1));
        boolean[] filled = new boolean[BOOKSHELF_SLOTS];
        for (int slot : slots) filled[slot] = true;
        BlockState state = processed.state();
        for (int i = 0; i < BOOKSHELF_SLOTS; i++) state = state.setValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(i), filled[i]);
        CompoundTag nbt = processed.nbt() != null ? processed.nbt().copy() : new CompoundTag();
        if (books.isEmpty()) nbt.remove("Items");
        else nbt.put("Items", itemsTag(server, books, slots));
        return new StructureTemplate.StructureBlockInfo(processed.pos(), state, nbt);
    }

    private static ListTag itemsTag(ServerLevel server, List<ItemStack> items, int[] slots) {
        DynamicOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        ListTag list = new ListTag();
        for (int i = 0; i < items.size(); i++)
            list.add(ItemStackWithSlot.CODEC.encodeStart(ops, new ItemStackWithSlot(slots[i], items.get(i))).getOrThrow());
        return list;
    }

    // ------------------------------------------------------------------ entities

    @Override
    public StructureTemplate.@Nullable StructureEntityInfo processEntity(LevelReader level, BlockPos seedPos,
            StructureTemplate.StructureEntityInfo original, StructureTemplate.StructureEntityInfo processed,
            StructurePlaceSettings settings, StructureTemplate template) {
        if (processed == null || processed.nbt == null) return processed;
        String id = processed.nbt.getStringOr("id", "");
        if (CUSHION.equals(id)) return cushion(level, seedPos, processed, template);
        if (!ARMOR_STAND.equals(id)) return processed;
        // placeEntities runs this for every entity of the piece in every chunk call, but only spawns those in the box
        BoundingBox box = settings.getBoundingBox();
        if (box != null && !box.isInside(processed.blockPos)) return processed;
        if (!processed.nbt.getCompoundOrEmpty("equipment").isEmpty()) return processed;
        try {
            ServerLevel server = level instanceof ServerLevelAccessor s ? s.getLevel() : null;
            if (server == null) return processed;
            long worldSeed = level instanceof WorldGenLevel w ? w.getSeed() : 0L;
            Map<EquipmentSlot, ItemStack> gear = new EnumMap<>(EquipmentSlot.class);
            for (ItemStack stack : roll(server, STAND_TABLE, processed.blockPos, BuildingDecor.mix(worldSeed, processed.blockPos.asLong(), BuildingDecor.SALT_STAND))) {
                Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
                if (stack.isEmpty() || equippable == null) continue;
                gear.putIfAbsent(equippable.slot(), stack);
            }
            if (gear.isEmpty()) return processed;
            DynamicOps<Tag> ops = server.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            CompoundTag equipment = new CompoundTag();
            gear.forEach((slot, stack) -> equipment.put(slot.getSerializedName(), ItemStack.CODEC.encodeStart(ops, stack).getOrThrow()));
            CompoundTag nbt = processed.nbt.copy();
            nbt.put("equipment", equipment);
            return new StructureTemplate.StructureEntityInfo(processed.pos, processed.blockPos, nbt);
        } catch (RuntimeException e) {
            LOGGER.error("Garrison armour stand decor failed at {}", processed.blockPos, e);
            return processed;
        }
    }

    /** Same origin and seed as {@link #bed}, so the cushions always match the beds. */
    private StructureTemplate.StructureEntityInfo cushion(LevelReader level, BlockPos origin, StructureTemplate.StructureEntityInfo processed,
            @Nullable StructureTemplate template) {
        if (template == null) return processed;
        try {
            long worldSeed = level instanceof WorldGenLevel w ? w.getSeed() : 0L;
            Set<String> beds = templateBeds(template);
            Optional<String> colour = BuildingDecor.cushionColour(beds, newBedColour(beds, worldSeed, origin));
            if (colour.isEmpty()) return processed;
            CompoundTag nbt = processed.nbt.copy();
            nbt.putString("color", colour.get());
            return new StructureTemplate.StructureEntityInfo(processed.pos, processed.blockPos, nbt);
        } catch (RuntimeException e) {
            LOGGER.error("Garrison cushion decor failed at {}", processed.blockPos, e);
            return processed;
        }
    }

    // ------------------------------------------------------------------ loot

    /** One seeded roll of a CHEST table at {@code pos}; never touches the level's random from a worldgen thread. */
    private static List<ItemStack> roll(ServerLevel server, ResourceKey<LootTable> key, BlockPos pos, long seed) {
        LootTable table = server.getServer().reloadableRegistries().getLootTable(key);
        LootParams params = new LootParams.Builder(server).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                .create(LootContextParamSets.CHEST);
        return table.getRandomItems(params, RandomSource.create(seed));
    }
}
