package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.TemplateBlocks;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Plants in the footprint of a generated garrison building: grass, tall grass, a flower and a two-block-tall flower put
 * into every cell of the footprint before placing the building (chunk by chunk, as worldgen does) are gone from the
 * template's air cells afterwards. A plant outside the footprint, the ground around it, and a non-plant block in an air
 * cell stay. Several styles, types and rotations.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class BuildingPlantGameTests {
    private record Case(String name, String style, String type, Rotation rotation) {}

    private static final List<Case> CASES = List.of(
            new Case("plains_barracks_none", "plains", "barracks", Rotation.NONE),
            new Case("plains_barracks_cw90", "plains", "barracks", Rotation.CLOCKWISE_90),
            new Case("desert_armoury_ccw90", "desert", "armoury", Rotation.COUNTERCLOCKWISE_90),
            new Case("plains_stable_cw180", "plains", "stable", Rotation.CLOCKWISE_180),
            new Case("taiga_guard_tower_cw90", "taiga", "guard_tower", Rotation.CLOCKWISE_90));
    private static final int CHUNKS = 4;
    private static final int MARGIN = 4;

    private BuildingPlantGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        for (int i = 0; i < CASES.size(); i++) {
            Case c = CASES.get(i);
            int index = i;
            Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "building_plants_" + c.name());
            event.registerTest(id, new GarrisonGameTests.LambdaTest(
                    new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 20_000, 1, true),
                    helper -> run(helper, c, index)));
        }
    }

    private static void run(GameTestHelper helper, Case c, int index) {
        ServerLevel level = helper.getLevel();
        // a far site of its own, away from the other tests
        BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(9000 + 300 * index, 0, 9000);
        int cx = corner.getX() >> 4, cz = corner.getZ() >> 4;
        force(level, cx, cz, true);
        BlockPos probe = new BlockPos(cx * 16 + 8, corner.getY(), cz * 16 + 8);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(probe)
                        && level.isPositionEntityTicking(probe.offset(CHUNKS * 16 - 16, 0, CHUNKS * 16 - 16)), "site chunks tick"))
                .thenExecute(() -> {
                    try {
                        check(helper, level, c, cx, cz);
                    } finally {
                        force(level, cx, cz, false);
                    }
                    helper.succeed();
                });
    }

    private static void force(ServerLevel level, int cx, int cz, boolean forced) {
        for (int x = -1; x <= CHUNKS; x++) for (int z = -1; z <= CHUNKS; z++) level.setChunkForced(cx + x, cz + z, forced);
    }

    private static boolean isPlant(BlockState s) {
        return (s.is(BlockTags.FLOWERS) && !s.is(BlockTags.LEAVES)) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN)
                || s.is(Blocks.LARGE_FERN) || s.is(Blocks.BUSH) || s.is(Blocks.DEAD_BUSH) || s.is(Blocks.SWEET_BERRY_BUSH)
                || s.is(Blocks.SHORT_DRY_GRASS) || s.is(Blocks.TALL_DRY_GRASS);
    }

    private static void check(GameTestHelper helper, ServerLevel level, Case c, int cx, int cz) {
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, cx * 16 + 8, cz * 16 + 8);
        // not chunk aligned, so the building spans several chunks; one lower than the ground, so the template floor replaces the
        // surface as in a village and the cells above it (template y1 and up) are air cells with ground level plants in them
        BlockPos pos = new BlockPos(cx * 16 + 17, ground - 1, cz * 16 + 17);
        var templates = level.getStructureTemplateManager();
        var processors = level.registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST)
                .getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, Identifier.parse(VillagePieces.processorsFor(c.style(), c.type()))));
        StructurePoolElement element = StructurePoolElement.legacy(GarrisonMod.MOD_ID + ":village/" + c.style() + "/" + c.type(), processors)
                .apply(StructureTemplatePool.Projection.RIGID);
        BoundingBox box = element.getBoundingBox(templates, pos, c.rotation());
        BoundingBox site = box.inflatedBy(MARGIN);
        String what = c.name();

        // 1. a clean placement shows which cells are air and which plants the template has itself
        flatSite(level, site, ground);
        placeByChunk(level, element, pos, c.rotation(), box);
        Set<BlockPos> ownPlants = new HashSet<>();
        Set<BlockPos> airCells = new HashSet<>();
        // only cells the template itself lists as air count: a cell of the box that the template does not list is not part of the building
        var templateCells = TemplateBlocks.world(templates.getOrEmpty(Identifier.parse(GarrisonMod.MOD_ID + ":village/" + c.style() + "/" + c.type())), pos, c.rotation());
        BlockPos stoneCell = null, leavesCell = null;
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), ground, box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState s = level.getBlockState(p);
            if (isPlant(s)) ownPlants.add(p.immutable());
            BlockState listed = templateCells.get(p);
            if (!s.isAir() || listed == null || !listed.isAir()) continue;
            airCells.add(p.immutable());
            if (level.getBlockState(p.above()).isAir() && level.getBlockState(p.below()).isAir() && p.getY() > ground + 1) {
                if (stoneCell == null) stoneCell = p.immutable();
                else if (leavesCell == null && p.distSqr(stoneCell) > 4) leavesCell = p.immutable();
            }
        }
        discardAll(level, site);
        helper.assertTrue(stoneCell != null && leavesCell != null, what + ": template has no two free air cells to use as probes");

        // 2. the same site with plants in the air cells of the footprint, a stone block and a leaves block in two air cells, plants outside
        flatSite(level, site, ground);
        // UPDATE_KNOWN_SHAPE: no shape update, so plants without soil below do not pop off while the others are set
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (BlockPos p : airCells) level.setBlock(p, plantFor(p, ground), flags);
        level.setBlock(stoneCell, Blocks.STONE.defaultBlockState(), flags);
        level.setBlock(leavesCell, Blocks.FLOWERING_AZALEA_LEAVES.defaultBlockState(), flags);
        // outside the footprint, inside the margin: a plant on the ground, and the ground itself
        BlockPos outside = new BlockPos(box.minX() - 2, ground, box.minZ() - 2);
        level.setBlock(outside, Blocks.POPPY.defaultBlockState(), flags);
        // the plants that really stand in the air cells right before placing, by kind
        int grass = 0, dry = 0, flower = 0;
        for (BlockPos p : airCells) {
            BlockState s = level.getBlockState(p);
            if (s.is(Blocks.SHORT_GRASS)) grass++;
            else if (s.is(Blocks.SHORT_DRY_GRASS)) dry++;
            else if (s.is(Blocks.POPPY)) flower++;
        }
        helper.assertTrue(grass > 0 && dry > 0 && flower > 0, what + ": one-block plants standing in air cells before placing: short grass " + grass
                + ", dry grass " + dry + ", poppy " + flower + " (each must be above 0)");
        placeByChunk(level, element, pos, c.rotation(), box);

        for (BlockPos p : BlockPos.betweenClosed(box.minX(), ground, box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState s = level.getBlockState(p);
            helper.assertTrue(!isPlant(s) || ownPlants.contains(p), what + ": plant left at " + p.immutable() + " (" + s.getBlock() + ")");
        }
        helper.assertTrue(level.getBlockState(stoneCell).is(Blocks.STONE), what + ": the stone block in an air cell at " + stoneCell + " was changed");
        helper.assertTrue(level.getBlockState(leavesCell).is(Blocks.FLOWERING_AZALEA_LEAVES),
                what + ": the flowering azalea leaves in an air cell at " + leavesCell + " were removed");
        helper.assertTrue(level.getBlockState(outside).is(Blocks.POPPY), what + ": the plant outside the footprint at " + outside + " was removed");
        helper.assertTrue(level.getBlockState(outside.below()).is(Blocks.DIRT), what + ": the ground next to the building was changed");
        helper.assertTrue(level.getBlockState(new BlockPos(box.minX() - 3, ground - 1, box.minZ() - 3)).is(Blocks.DIRT),
                what + ": the ground around the building was changed");
        discardAll(level, site);
    }

    /** The plants of the test, by column: short grass, a flower, tall grass (two halves), a tall flower (two halves), dry grass. */
    private static BlockState plantFor(BlockPos p, int ground) {
        boolean lower = ((p.getY() - ground) & 1) == 0;
        DoubleBlockHalf half = lower ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER;
        return switch (Math.floorMod(p.getX() + p.getZ(), 5)) {
            case 0 -> Blocks.SHORT_GRASS.defaultBlockState();
            case 1 -> Blocks.POPPY.defaultBlockState();
            case 2 -> Blocks.TALL_GRASS.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, half);
            case 3 -> Blocks.PEONY.defaultBlockState().setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, half);
            default -> Blocks.SHORT_DRY_GRASS.defaultBlockState();
        };
    }

    /** Dirt up to the ground level, air above, in the whole site. */
    private static void flatSite(ServerLevel level, BoundingBox site, int ground) {
        for (BlockPos p : BlockPos.betweenClosed(site.minX(), ground - 8, site.minZ(), site.maxX(), site.maxY() + 4, site.maxZ())) {
            level.setBlock(p, p.getY() < ground ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        }
    }

    private static void discardAll(ServerLevel level, BoundingBox site) {
        AABB area = AABB.of(site.inflatedBy(2));
        level.getEntitiesOfClass(Villager.class, area).forEach(Entity::discard);
        level.getEntitiesOfClass(Guard.class, area).forEach(Entity::discard);
    }

    /** Places the building like the village pools do, once per chunk it touches. */
    private static void placeByChunk(ServerLevel level, StructurePoolElement element, BlockPos pos, Rotation rotation, BoundingBox box) {
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
            for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                BoundingBox chunkBB = new BoundingBox(x * 16, level.getMinY(), z * 16, x * 16 + 15, level.getMaxY(), z * 16 + 15);
                element.place(level.getStructureTemplateManager(), level, level.structureManager(), level.getChunkSource().getGenerator(), pos, pos,
                        rotation, chunkBB, RandomSource.create(pos.asLong()), LiquidSettings.APPLY_WATERLOGGING, false);
            }
        }
    }
}
