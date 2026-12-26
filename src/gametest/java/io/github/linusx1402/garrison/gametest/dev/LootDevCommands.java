package io.github.linusx1402.garrison.gametest.dev;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.BuildingDecor;
import io.github.linusx1402.garrison.worldgen.BuildingDecorProcessor;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChiseledBookShelfBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Dev only (gametest source set): the in-game check of the garrison building loot and decor. Driven by
 * {@link io.github.linusx1402.garrison.gametest.client.LootCheckDriver}; results go to the log with the prefix
 * {@code [lootcheck]}.
 *
 * <ul>
 *   <li>{@code /garrisondev lootcheck} (superflat): places each of the 15 buildings 6 times (4 rotations plus 2 more, at
 *       varied offsets) the way world generation does, with one {@code place()} call per chunk column the piece touches,
 *       then checks containers, shelves, chiseled bookshelves, armour stands, beds, the entrance block, guards and item
 *       entities, unpacks every container and logs samples and a summary. Area: x 0..143, z 0..359 (forceload it first).</li>
 *   <li>{@code /garrisondev lootvillages <perStyle>} (normal world): the same checks on garrison buildings of naturally
 *       generated villages (the WorldGenRegion path), plus a count of floor blocks with air below them.</li>
 * </ul>
 * Both bump {@link #finished} when done and leave camera spots for screenshots in {@link #shots}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class LootDevCommands {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String P = "[lootcheck] ";
    public static final BlockPos ORIGIN = new BlockPos(0, -61, 0);
    static final int PITCH = 24, PLACEMENTS = 6;
    private static final Rotation[] ROTATIONS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180,
            Rotation.COUNTERCLOCKWISE_90, Rotation.NONE, Rotation.CLOCKWISE_90};
    private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Pattern PIECE = Pattern.compile(GarrisonMod.MOD_ID + ":village/(plains|desert|savanna|taiga|snowy)/(barracks|guard_tower|armoury|stable)");

    /** Number of finished lootcheck commands, so the driver can wait for them. */
    public static volatile int finished;
    /** Camera spots for the driver: name to a {@code tp} argument string ("x y z facing x y z"). */
    public static final Map<String, String> shots = new LinkedHashMap<>();

    private LootDevCommands() {}

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("garrisondev")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("lootcheck").executes(c -> done(lootCheck(c.getSource()))))
                .then(Commands.literal("lootvillages").then(Commands.argument("perStyle", IntegerArgument.integer(1, 40))
                        .executes(c -> done(lootVillages(c.getSource(), IntegerArgument.getInteger(c, "perStyle")))))));
    }

    private static int done(int result) {
        finished++;
        return result;
    }

    /** One placed building, from the dev placement or from a village. */
    record Placed(String name, String style, String type, BlockPos pos, Rotation rotation, BoundingBox box, StructureTemplate template) {}

    /** Totals over all checked placements. */
    static final class Stats {
        final Map<String, Integer> problemsPerBuilding = new TreeMap<>();
        final List<String> problems = new ArrayList<>();
        int placements, recoloured, kept, noColouredBeds;
        int shelfSlotsFilled, shelfSlotsEmpty, shelvesFilled, shelvesEmpty, bookshelves, bookshelvesWithBooks, standsWithGear, standsBare, containers, torches;
        int floating;
        final Map<String, RandomizableContainer> sampleContainer = new TreeMap<>();
        final List<String> shelfSamples = new ArrayList<>(), bookshelfSamples = new ArrayList<>(), standSamples = new ArrayList<>();
        final List<RandomizableContainer> allContainers = new ArrayList<>();

        void problem(Placed p, String text) {
            problems.add(p.name() + ": " + text);
            problemsPerBuilding.merge(p.style() + "/" + p.type(), 1, Integer::sum);
            LOG.warn(P + "PROBLEM {}: {}", p.name(), text);
        }
    }

    // ------------------------------------------------------------------ lootcheck (superflat)

    static int lootCheck(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        var templates = level.getStructureTemplateManager();
        Stats stats = new Stats();
        shots.clear();
        List<Placed> placed = new ArrayList<>();
        List<DevCommands.Building> buildings = DevCommands.buildings(templates);
        for (int b = 0; b < buildings.size(); b++) {
            String style = buildings.get(b).style(), type = buildings.get(b).type();
            String location = buildings.get(b).location();
            var processors = level.registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST)
                    .getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, buildings.get(b).processors()));
            StructurePoolElement element = StructurePoolElement.legacy(location, processors).apply(StructureTemplatePool.Projection.RIGID);
            StructureTemplate template = templates.getOrEmpty(Identifier.parse(location));
            for (int k = 0; k < PLACEMENTS; k++) {
                Rotation rotation = ROTATIONS[k];
                // the box's corner goes to the cell corner plus a varied offset, so chunk borders cut each placement differently
                BoundingBox atZero = element.getBoundingBox(templates, BlockPos.ZERO, rotation);
                int offX = 1 + (k * 5 + b * 3) % 7, offZ = 1 + (k * 3 + b) % 6;
                BlockPos corner = ORIGIN.offset(k * PITCH + offX, 0, b * PITCH + offZ);
                BlockPos pos = new BlockPos(corner.getX() - atZero.minX(), ORIGIN.getY(), corner.getZ() - atZero.minZ());
                BoundingBox box = element.getBoundingBox(templates, pos, rotation);
                int calls = 0;
                for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
                    for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                        BoundingBox chunkBox = new BoundingBox(cx << 4, level.getMinY(), cz << 4, (cx << 4) + 15, level.getMaxY(), (cz << 4) + 15);
                        element.place(templates, level, level.structureManager(), level.getChunkSource().getGenerator(), pos, pos, rotation,
                                chunkBox, RandomSource.create(BuildingDecor.mix(pos.asLong(), cx, cz)), LiquidSettings.APPLY_WATERLOGGING, false);
                        calls++;
                    }
                DevCommands.placeSpawns(level, template, pos, rotation);
                Placed p = new Placed(style + "/" + type + " #" + k, style, type, pos, rotation, box, template);
                LOG.info(P + "placed {} at {} rotation {} box {}..{} in {} chunk calls", p.name(), pos.toShortString(), rotation,
                        new BlockPos(box.minX(), box.minY(), box.minZ()).toShortString(), new BlockPos(box.maxX(), box.maxY(), box.maxZ()).toShortString(), calls);
                placed.add(p);
            }
        }
        for (Placed p : placed) check(level, p, stats, false);
        finish(level, stats, "lootcheck");

        // camera spots
        for (Placed p : placed) {
            if (p.name().equals("plains/armoury #0")) interiorShot(level, p, "plains_armoury_interior", true, false);
            if (p.name().equals("snowy/barracks #0")) {
                interiorShot(level, p, "snowy_barracks_interior", false, true);
                interiorShot(level, p, "snowy_barracks_shelves", true, false);
            }
        }
        for (String tower : List.of("plains/guard_tower", "savanna/guard_tower", "taiga/barracks"))
            for (Placed p : placed) if (!shots.containsKey("tower_bookshelf") && p.name().startsWith(tower)) bookshelfShot(level, p);
        shots.put("lootcheck_overview", tp(new Vec3(-24, -30, -30), new Vec3(70, -61, 110)));
        LOG.info(P + "camera spots {}", shots);
        int problems = stats.problems.size();
        source.sendSuccess(() -> Component.literal("lootcheck: " + placed.size() + " placements, " + problems + " problems (see log)"), false);
        return problems;
    }

    // ------------------------------------------------------------------ lootvillages (real world generation)

    static int lootVillages(CommandSourceStack source, int perStyle) {
        ServerLevel level = source.getLevel();
        var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        var templates = level.getStructureTemplateManager();
        Stats stats = new Stats();
        shots.clear();
        List<Long> seen = new ArrayList<>();
        int villages = 0;
        List<Placed> all = new ArrayList<>();
        for (int s = 0; s < DevCommands.STYLES.size(); s++) {
            String style = DevCommands.STYLES.get(s);
            Holder<Structure> holder = structures.getOrThrow(ResourceKey.create(Registries.STRUCTURE, Identifier.withDefaultNamespace("village_" + style)));
            for (int n = 0; n < perStyle; n++) {
                BlockPos from = new BlockPos(n * 1700 - s * 800 + 400, 64, s * 1600 - n * 1100 - 300);
                Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator()
                        .findNearestMapStructure(level, HolderSet.direct(holder), from, 100, false);
                if (found == null) continue;
                ChunkPos cp = ChunkPos.containing(found.getFirst());
                if (seen.contains(ChunkPos.pack(cp.x(), cp.z()))) continue;
                seen.add(ChunkPos.pack(cp.x(), cp.z()));
                StructureStart start = level.getChunk(cp.x(), cp.z(), ChunkStatus.STRUCTURE_STARTS).getStartForStructure(holder.value());
                if (start == null || start.getPieces().isEmpty()) continue;
                villages++;
                List<String> names = new ArrayList<>();
                for (StructurePiece piece : start.getPieces()) {
                    if (!(piece instanceof PoolElementStructurePiece pe)) continue;
                    Matcher m = PIECE.matcher(pe.getElement().toString());
                    if (!m.find()) continue;
                    BoundingBox box = piece.getBoundingBox();
                    BoundingBox around = box.inflatedBy(16);
                    for (int cx = around.minX() >> 4; cx <= around.maxX() >> 4; cx++)
                        for (int cz = around.minZ() >> 4; cz <= around.maxZ() >> 4; cz++) level.getChunk(cx, cz);
                    StructureTemplate template = templates.getOrEmpty(Identifier.parse(m.group()));
                    Placed p = new Placed(m.group(1) + "/" + m.group(2) + " in village " + style + "@" + cp.x() * 16 + "," + cp.z() * 16,
                            m.group(1), m.group(2), pe.getPosition(), pe.getRotation(), box, template);
                    names.add(m.group(1) + "/" + m.group(2));
                    all.add(p);
                }
                LOG.info(P + "village {} at chunk {}: garrison buildings {}", style, cp, names);
            }
        }
        for (Placed p : all) check(level, p, stats, true);
        finish(level, stats, "lootvillages (" + villages + " villages, " + all.size() + " garrison buildings)");
        for (Placed p : all) {
            if (!shots.containsKey("natural_snowy_exterior") && p.style().equals("snowy") && p.type().equals("barracks")) exteriorShot(p, "natural_snowy_exterior");
            if (!shots.containsKey("natural_armoury_interior") && p.type().equals("armoury")) interiorShot(level, p, "natural_armoury_interior", true, false);
            if (!shots.containsKey("natural_barracks_interior") && p.type().equals("barracks")) interiorShot(level, p, "natural_barracks_interior", true, true);
            if (!shots.containsKey("natural_tower_exterior") && p.type().equals("guard_tower")) exteriorShot(p, "natural_tower_exterior");
        }
        for (Placed p : all) if (!shots.containsKey("natural_snowy_exterior") && p.style().equals("snowy")) exteriorShot(p, "natural_snowy_exterior");
        LOG.info(P + "camera spots {}", shots);
        int problems = stats.problems.size(), v = villages, b = all.size();
        source.sendSuccess(() -> Component.literal("lootvillages: " + v + " villages, " + b + " garrison buildings, " + problems + " problems"), false);
        return problems;
    }

    // ------------------------------------------------------------------ checks

    private static void check(ServerLevel level, Placed p, Stats stats, boolean natural) {
        stats.placements++;
        BoundingBox box = p.box();
        Set<String> colours = new TreeSet<>();
        int straw = 0, shelvesFilled = 0, shelvesEmpty = 0;
        Map<String, Integer> containerTables = new TreeMap<>();
        Set<String> shelfItems = new TreeSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity) {
                RandomizableContainer rc = (RandomizableContainer) be;
                stats.containers++;
                var table = rc.getLootTable();
                if (table == null) {
                    stats.problem(p, BuiltInRegistries.BLOCK.getKey(block).getPath() + " at " + pos.toShortString() + " has no LootTable, holds " + items((Container) be));
                } else {
                    String id = table.identifier().toString();
                    containerTables.merge(id.replace(GarrisonMod.MOD_ID + ":", ""), 1, Integer::sum);
                    stats.sampleContainer.putIfAbsent(id, rc);
                    stats.allContainers.add(rc);
                }
            } else if (block instanceof ShelfBlock && be instanceof Container c) {
                List<ItemStack> items = list(c);
                stats.shelfSlotsFilled += items.size();
                stats.shelfSlotsEmpty += c.getContainerSize() - items.size();
                if (items.isEmpty()) { shelvesEmpty++; stats.shelvesEmpty++; }
                else { shelvesFilled++; stats.shelvesFilled++; }
                for (ItemStack stack : items) {
                    shelfItems.add(id(stack));
                    if (stack.is(Items.TORCH)) { stats.torches++; stats.problem(p, "torch on a shelf at " + pos.toShortString()); }
                }
                if (!items.isEmpty() && stats.shelfSamples.size() < 3)
                    stats.shelfSamples.add(p.name() + " shelf " + pos.toShortString() + ": " + describe(c));
            } else if (block instanceof ChiseledBookShelfBlock && be instanceof Container c) {
                stats.bookshelves++;
                boolean any = false;
                for (int i = 0; i < c.getContainerSize(); i++) {
                    ItemStack stack = c.getItem(i);
                    boolean occupied = state.getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(i));
                    if (occupied == stack.isEmpty())
                        stats.problem(p, "chiseled bookshelf " + pos.toShortString() + " slot " + i + " occupied=" + occupied + " holds " + id(stack));
                    if (!stack.isEmpty()) any = true;
                    if (stack.is(Items.TORCH)) stats.torches++;
                }
                if (any) stats.bookshelvesWithBooks++;
                if (any && stats.bookshelfSamples.size() < 3)
                    stats.bookshelfSamples.add(p.name() + " chiseled bookshelf " + pos.toShortString() + ": " + describe(c) + " state " + occupiedBits(state));
            } else if (state.is(Blocks.STRAW_BED)) {
                straw++;
            } else if (block instanceof BedBlock bed) {
                colours.add(bed.getColor().getName());
                if (state.getValue(BedBlock.PART) == BedPart.FOOT) {
                    BlockState head = level.getBlockState(pos.relative(state.getValue(BedBlock.FACING)));
                    if (!head.is(block) || head.getValue(BedBlock.PART) != BedPart.HEAD)
                        stats.problem(p, "bed foot " + state + " at " + pos.toShortString() + " has head " + head);
                }
            }
        }

        // beds
        Set<String> original = BuildingDecorProcessor.templateBeds(p.template());
        int strawInTemplate = p.template().filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.STRAW_BED).size();
        if (straw != strawInTemplate) stats.problem(p, straw + " straw bed blocks, template has " + strawInTemplate);
        String bedNote;
        if (original.isEmpty()) {
            stats.noColouredBeds++;
            bedNote = "no coloured beds";
            if (!colours.isEmpty()) stats.problem(p, "coloured beds " + colours + " but the template has none");
        } else if (colours.size() != 1) {
            bedNote = "colours " + colours;
            stats.problem(p, "bed colours " + colours + " (template " + original + ")");
        } else {
            String colour = colours.iterator().next();
            if (original.contains(colour)) { stats.kept++; bedNote = colour + " (original)"; }
            else if (BuildingDecor.BED_PALETTE.get(p.style()).contains(colour)) { stats.recoloured++; bedNote = colour + " (recoloured from " + original + ")"; }
            else { bedNote = colour + " (not in palette)"; stats.problem(p, "bed colour " + colour + " not in the " + p.style() + " palette"); }
        }

        // armour stands
        List<String> standGear = new ArrayList<>();
        for (ArmorStand stand : level.getEntitiesOfClass(ArmorStand.class, AABB.of(box).inflate(1))) {
            List<String> parts = new ArrayList<>();
            for (EquipmentSlot slot : ARMOUR) {
                ItemStack stack = stand.getItemBySlot(slot);
                if (stack.isEmpty()) continue;
                parts.add(slot.getName() + "=" + id(stack));
                if (stack.is(Items.TORCH)) stats.torches++;
                var equippable = stack.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
                if (equippable == null || equippable.slot() != slot) stats.problem(p, "stand " + stand.blockPosition().toShortString() + " wears " + id(stack) + " in " + slot.getName());
            }
            if (parts.isEmpty()) stats.standsBare++; else stats.standsWithGear++;
            String text = stand.blockPosition().toShortString() + (parts.isEmpty() ? " bare" : " " + String.join(" ", parts));
            standGear.add(text);
            if (!parts.isEmpty() && stats.standSamples.size() < 3) stats.standSamples.add(p.name() + " stand " + text);
        }

        // entrance block
        String entrance = "?";
        var jigsaws = p.template().filterBlocks(p.pos(), new StructurePlaceSettings().setRotation(p.rotation()), Blocks.JIGSAW);
        // the stable also has spawn, villager and cat jigsaws: only the entrances are checked
        jigsaws = jigsaws.stream().filter(j -> j.nbt() != null
                && "minecraft:building_entrance".equals(j.nbt().getStringOr("name", ""))).toList();
        if (jigsaws.isEmpty()) stats.problem(p, "no entrance jigsaw in the template");
        for (var jigsaw : jigsaws) {
            BlockPos at = jigsaw.pos();
            entrance = BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock()) + " at " + at.toShortString();
            if (p.style().equals("snowy") && !p.type().equals("armoury") && !level.getBlockState(at).is(Blocks.SPRUCE_PLANKS))
                stats.problem(p, "entrance is " + entrance + ", needs minecraft:spruce_planks");
            if (level.getBlockState(at).is(Blocks.JIGSAW)) stats.problem(p, "jigsaw left at " + at.toShortString());
        }

        // guards and item entities
        int guards = level.getEntitiesOfClass(Guard.class, AABB.of(box).inflate(1)).size();
        int nearby = level.getEntitiesOfClass(Guard.class, AABB.of(box).inflate(natural ? 1 : 4)).size();
        int itemEntities = level.getEntitiesOfClass(ItemEntity.class, AABB.of(box).inflate(1)).size();
        int structureBlocks = 0;
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
            if (level.getBlockState(pos).is(Blocks.STRUCTURE_BLOCK)) structureBlocks++;
        // the stable has one mounted guard, every other building one guard per marker
        int wanted = p.type().equals("stable") ? 1 : GuardSpawns.markerCount(p.template());
        if (natural) {
            // natural villages: villagers' guards or other buildings' guards may walk in; only the minimum is certain
            if (guards < wanted) stats.problem(p, guards + " guards, needs " + wanted);
        } else {
            if (guards != wanted) stats.problem(p, guards + " guards, needs " + wanted);
            if (nearby != guards) stats.problem(p, (nearby - guards) + " stray guards next to the building");
        }
        if (itemEntities != 0) stats.problem(p, itemEntities + " item entities");
        if (structureBlocks != 0) stats.problem(p, structureBlocks + " structure blocks left");

        // ground: floor blocks (layer 1) with air under them (layer 0)
        int floating = 0;
        if (natural) {
            for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) {
                BlockState floor = level.getBlockState(new BlockPos(x, box.minY() + 1, z));
                BlockState under = level.getBlockState(new BlockPos(x, box.minY(), z));
                if (!floor.isAir() && floor.isSolidRender() && (under.isAir() || !under.getFluidState().isEmpty())) floating++;
            }
            stats.floating += floating;
        }

        LOG.info(P + "{} rot {}: containers {}; shelves filled {} empty {}, items {}; beds {} straw {}; stands {}; entrance {}; guards {} items {}{}",
                p.name(), p.rotation(), containerTables, shelvesFilled, shelvesEmpty, shelfItems, bedNote, straw, standGear, entrance,
                guards, itemEntities, natural ? "; floor blocks over air " + floating : "");
    }

    private static void finish(ServerLevel level, Stats stats, String what) {
        // unpack every container (the placements are throwaway): samples per table and the torch check
        Map<String, String> samples = new TreeMap<>();
        for (RandomizableContainer rc : stats.allContainers) {
            var table = rc.getLootTable();
            if (table == null) continue;
            String id = table.identifier().toString();
            rc.unpackLootTable(null);
            Container c = (Container) rc;
            for (ItemStack stack : list(c)) if (stack.is(Items.TORCH)) stats.torches++;
            samples.putIfAbsent(id, describe(c));
        }
        LOG.info(P + "{}: container samples (one unpacked container per table):", what);
        samples.forEach((id, items) -> LOG.info(P + "  sample {}: {}", id, items));
        stats.shelfSamples.forEach(s -> LOG.info(P + "  sample {}", s));
        stats.bookshelfSamples.forEach(s -> LOG.info(P + "  sample {}", s));
        stats.standSamples.forEach(s -> LOG.info(P + "  sample {}", s));

        // in villages the sample is small and random: the both-ways rules are only reported there
        boolean strict = what.startsWith("lootcheck");
        List<String> overall = new ArrayList<>();
        if (stats.shelvesFilled == 0 || stats.shelvesEmpty == 0) overall.add("shelves filled " + stats.shelvesFilled + " empty " + stats.shelvesEmpty + ": needs both");
        if (stats.bookshelves > 0 && stats.bookshelvesWithBooks == 0) overall.add("no chiseled bookshelf has books");
        if (stats.standsWithGear == 0 || stats.standsBare == 0) overall.add("stands with gear " + stats.standsWithGear + " bare " + stats.standsBare + ": needs both");
        if (stats.recoloured == 0 || stats.kept == 0) overall.add("beds recoloured " + stats.recoloured + " kept " + stats.kept + ": needs both");
        if (stats.torches != 0) overall.add(stats.torches + " torches");
        if (!strict) { overall.removeIf(s -> s.endsWith("needs both") || s.startsWith("no chiseled")); }
        overall.forEach(s -> LOG.warn(P + "PROBLEM overall: {}", s));
        stats.problems.addAll(overall);

        for (DevCommands.Building building : DevCommands.buildings(level.getStructureTemplateManager()))
            LOG.info(P + "summary {}/{}: {} problems", building.style(), building.type(),
                    stats.problemsPerBuilding.getOrDefault(building.style() + "/" + building.type(), 0));
        LOG.info(P + "summary {}: {} placements, {} problems; containers {} (tables {}); shelves filled {} empty {} (slots filled {} empty {}); chiseled bookshelves {} with books {}; "
                        + "stands with gear {} bare {}; beds recoloured {} original {} (no coloured beds {}); torches {}{}",
                what, stats.placements, stats.problems.size(), stats.containers, samples.size(), stats.shelvesFilled, stats.shelvesEmpty, stats.shelfSlotsFilled, stats.shelfSlotsEmpty,
                stats.bookshelves, stats.bookshelvesWithBooks, stats.standsWithGear, stats.standsBare, stats.recoloured, stats.kept,
                stats.noColouredBeds, stats.torches, what.startsWith("lootvillages") ? "; floor blocks over air " + stats.floating : "");
        LOG.info(P + "RESULT {}: {}", what, stats.problems.isEmpty() ? "CLEAN" : stats.problems.size() + " PROBLEMS");
    }

    // ------------------------------------------------------------------ camera spots

    private static String tp(Vec3 feet, Vec3 at) {
        return String.format(Locale.ROOT, "%.2f %.2f %.2f facing %.2f %.2f %.2f", feet.x, feet.y, feet.z, at.x, at.y, at.z);
    }

    /** Picks the floor spot inside the building that sees the most shelves and stands (and beds) and faces their middle. */
    private static void interiorShot(ServerLevel level, Placed p, String name, boolean shelvesAndStands, boolean beds) {
        BoundingBox box = p.box();
        List<Vec3> targets = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            Block block = level.getBlockState(pos).getBlock();
            if ((shelvesAndStands && block instanceof ShelfBlock) || (beds && block instanceof BedBlock)) targets.add(Vec3.atCenterOf(pos));
        }
        if (shelvesAndStands)
            for (ArmorStand stand : level.getEntitiesOfClass(ArmorStand.class, AABB.of(box).inflate(1))) targets.add(stand.position().add(0, 1.2, 0));
        camera(level, p, name, targets, 2);
    }

    /** The floor spot under a roof in the building that sees the most targets (then the farthest), facing their middle. */
    private static void camera(ServerLevel level, Placed p, String name, List<Vec3> targets, double minDist) {
        BoundingBox box = p.box();
        if (targets.isEmpty()) return;
        BlockPos best = null;
        List<Vec3> bestSeen = List.of();
        double bestScore = -1;
        for (BlockPos c : BlockPos.betweenClosed(box.minX() + 1, box.minY() + 1, box.minZ() + 1, box.maxX() - 1, box.maxY() - 2, box.maxZ() - 1)) {
            if (!level.getBlockState(c).isAir() || !level.getBlockState(c.above()).isAir() || level.getBlockState(c.below()).isAir()) continue;
            if (!roofed(level, c, box)) continue;
            Vec3 eye = new Vec3(c.getX() + 0.5, c.getY() + 1.62, c.getZ() + 0.5);
            List<Vec3> seen = new ArrayList<>();
            double dist = 0;
            for (Vec3 t : targets) {
                double d = eye.distanceTo(t);
                if (d < minDist || d > 8) continue;
                BlockHitResult hit = level.clip(new ClipContext(eye, t, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, net.minecraft.world.phys.shapes.CollisionContext.empty()));
                if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(BlockPos.containing(t))) { seen.add(t); dist += d; }
            }
            double score = seen.size() + dist / 100;
            if (score > bestScore) { bestScore = score; best = c.immutable(); bestSeen = seen; }
        }
        if (best == null || bestSeen.isEmpty()) return;
        Vec3 mid = Vec3.ZERO;
        for (Vec3 t : bestSeen) mid = mid.add(t);
        mid = mid.scale(1.0 / bestSeen.size());
        shots.put(name, tp(new Vec3(best.getX() + 0.5, best.getY(), best.getZ() + 0.5), mid));
        LOG.info(P + "camera {} in {}: sees {} of {} targets", name, p.name(), bestSeen.size(), targets.size());
    }

    private static boolean roofed(ServerLevel level, BlockPos c, BoundingBox box) {
        for (int y = c.getY() + 2; y <= box.maxY(); y++) if (!level.getBlockState(new BlockPos(c.getX(), y, c.getZ())).isAir()) return true;
        return false;
    }

    /** Close up of the first chiseled bookshelf with books. */
    private static void bookshelfShot(ServerLevel level, Placed p) {
        BoundingBox box = p.box();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof ChiseledBookShelfBlock) || !(level.getBlockEntity(pos) instanceof Container c) || list(c).isEmpty()) continue;
            // aim at a point just in front of the books, so only spots on the front side can see it
            var facing = state.getValue(ChiseledBookShelfBlock.FACING);
            camera(level, p, "tower_bookshelf", List.of(Vec3.atCenterOf(pos).add(facing.getStepX() * 0.55, 0, facing.getStepZ() * 0.55)), 1.2);
            LOG.info(P + "camera tower_bookshelf in {}: {} {} state {}", p.name(), pos.toShortString(), describe(c), occupiedBits(state));
            return;
        }
    }

    private static void exteriorShot(Placed p, String name) {
        BoundingBox box = p.box();
        Vec3 centre = new Vec3((box.minX() + box.maxX() + 1) / 2.0, box.minY() + 1, (box.minZ() + box.maxZ() + 1) / 2.0);
        shots.put(name, tp(centre.add(-11, 7, -13), centre));
    }

    // ------------------------------------------------------------------ helpers

    private static List<ItemStack> list(Container c) {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < c.getContainerSize(); i++) if (!c.getItem(i).isEmpty()) out.add(c.getItem(i));
        return out;
    }

    private static String items(Container c) {
        return list(c).isEmpty() ? "nothing" : describe(c);
    }

    private static String describe(Container c) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack stack = c.getItem(i);
            if (!stack.isEmpty()) parts.add(i + ":" + stack.getCount() + "x" + id(stack) + extras(stack));
        }
        return parts.isEmpty() ? "(empty)" : String.join(", ", parts);
    }

    private static String id(ItemStack stack) {
        return stack.isEmpty() ? "-" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().replace("minecraft:", "");
    }

    /** Potion contents and enchantments, short. */
    private static String extras(ItemStack stack) {
        List<String> out = new ArrayList<>();
        var potion = stack.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
        if (potion != null) potion.potion().ifPresent(h -> out.add(h.getRegisteredName().replace("minecraft:", "")));
        var stored = stack.get(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS);
        if (stored != null) stored.entrySet().forEach(e -> out.add(e.getKey().getRegisteredName().replace("minecraft:", "") + " " + e.getIntValue()));
        var ench = stack.get(net.minecraft.core.component.DataComponents.ENCHANTMENTS);
        if (ench != null) ench.entrySet().forEach(e -> out.add(e.getKey().getRegisteredName().replace("minecraft:", "") + " " + e.getIntValue()));
        return out.isEmpty() ? "" : "{" + String.join(",", out) + "}";
    }

    private static String occupiedBits(BlockState state) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 6; i++) s.append(state.getValue(ChiseledBookShelfBlock.SLOT_OCCUPIED_PROPERTIES.get(i)) ? '1' : '0');
        return s.toString();
    }

}
