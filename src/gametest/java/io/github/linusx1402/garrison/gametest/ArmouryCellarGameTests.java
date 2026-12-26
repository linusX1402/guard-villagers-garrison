package io.github.linusx1402.garrison.gametest;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import org.slf4j.Logger;

/** The optional cellar under the desert armoury: that villages get it, its hatch and its varied walls. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ArmouryCellarGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ARMOURY = GarrisonMod.MOD_ID + ":village/desert/armoury";
    private static final String CELLAR = ARMOURY + "_cellar";
    private static final int STARTS = 240, PLACEMENTS = 24;

    private ArmouryCellarGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "armoury_cellar_villages", ArmouryCellarGameTests::villages);
        register(event, "armoury_cellar_placement", ArmouryCellarGameTests::placement);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 400, 1, true), body));
    }

    /** Real jigsaw assembly: some desert armouries have a cellar and some have none, and it hangs right below, turned alike. */
    private static void villages(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var access = level.registryAccess();
        var generator = level.getChunkSource().getGenerator();
        var randomState = level.getChunkSource().randomState();
        var sampler = randomState.createClimateSampler(SamplerContext.builder().build());
        Holder<Structure> village = access.lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_DESERT);
        List<String> problems = new ArrayList<>();
        int armouries = 0, cellars = 0;
        Set<Rotation> rotations = new HashSet<>();
        for (int i = 0; i < STARTS; i++) {
            ChunkPos chunk = new ChunkPos(-4000 + (i % 16) * 40, 3000 + (i / 16) * 40);
            StructureStart start = village.value().generate(village, level.dimension(), access, generator, generator.getBiomeSource(),
                    sampler, randomState, level.getStructureTemplateManager(), level.getSeed(), chunk, level, biome -> true);
            if (start == null) continue;
            PoolElementStructurePiece armoury = null, cellar = null;
            for (StructurePiece piece : start.getPieces()) {
                if (!(piece instanceof PoolElementStructurePiece pooled)) continue;
                String id = VillagePieces.templateId(pooled.getElement());
                if (ARMOURY.equals(id)) armoury = pooled;
                if (CELLAR.equals(id)) {
                    cellar = pooled;
                    if (armoury == null) problems.add("cellar before its armoury at " + chunk);
                }
            }
            if (armoury != null) armouries++;
            if (cellar == null || armoury == null) continue;
            cellars++;
            rotations.add(cellar.getRotation());
            BoundingBox a = armoury.getBoundingBox(), c = cellar.getBoundingBox();
            if (cellar.getRotation() != armoury.getRotation()) problems.add("cellar turned against its armoury at " + chunk);
            if (c.maxY() != a.minY() - 1) problems.add("cellar not right below the armoury at " + chunk);
            if (c.minX() < a.minX() || c.maxX() > a.maxX() || c.minZ() < a.minZ() || c.maxZ() > a.maxZ())
                problems.add("cellar sticks out from under the armoury at " + chunk);
        }
        LOGGER.info("Desert village starts: {} armouries, {} with a cellar, rotations {}", armouries, cellars, rotations);
        if (cellars == 0 || cellars == armouries) problems.add(cellars + " of " + armouries + " armouries have a cellar, expected about half");
        helper.assertTrue(problems.isEmpty(), "armoury cellar villages: " + String.join("; ", problems));
        helper.succeed();
    }

    private static StructurePoolElement element(ServerLevel level, String pool, String template) {
        StructureTemplatePool p = level.registryAccess().lookupOrThrow(Registries.TEMPLATE_POOL)
                .getValue(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/desert/" + pool));
        return p.getTemplates().stream().map(e -> e.getFirst()).filter(e -> template.equals(VillagePieces.templateId(e))).findFirst().orElseThrow();
    }

    /** Places {@code element} in two calls, split along x like at a chunk border, or in one. */
    private static void place(ServerLevel level, StructurePoolElement element, BlockPos origin, Rotation rotation, boolean split) {
        BoundingBox b = element.getBoundingBox(level.getStructureTemplateManager(), origin, rotation);
        int mid = split ? (b.minX() + b.maxX()) / 2 : b.maxX();
        List<BoundingBox> parts = new ArrayList<>(List.of(new BoundingBox(b.minX(), b.minY(), b.minZ(), mid, b.maxY() + 2, b.maxZ())));
        if (split) parts.add(new BoundingBox(mid + 1, b.minY(), b.minZ(), b.maxX(), b.maxY() + 2, b.maxZ()));
        for (BoundingBox part : parts)
            element.place(level.getStructureTemplateManager(), level, level.structureManager(), level.getChunkSource().getGenerator(), origin,
                    origin, rotation, part, RandomSource.create(origin.asLong()), LiquidSettings.APPLY_WATERLOGGING, false);
    }

    private static List<BlockState> states(ServerLevel level, BoundingBox b) {
        List<BlockState> out = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) out.add(level.getBlockState(p));
        return out;
    }

    /** Hatch and walls in all four rotations: closed without a cellar, open and climbable with one, whole or in chunk parts. */
    private static void placement(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var templates = level.getStructureTemplateManager();
        StructurePoolElement armoury = element(level, "garrison", ARMOURY), cellar = element(level, "armoury_cellar", CELLAR);
        List<String> problems = new ArrayList<>();
        Set<Integer> stairCounts = new HashSet<>();
        for (int n = 0; n < PLACEMENTS; n++) {
            Rotation rotation = Rotation.values()[n % 4];
            BlockPos origin = helper.absolutePos(new BlockPos(n % 5, 60 + n / 5, 0));
            BlockPos cellarOrigin = origin.below(templates.getOrEmpty(Identifier.parse(CELLAR)).getSize().getY());
            BoundingBox a = armoury.getBoundingBox(templates, origin, rotation), c = cellar.getBoundingBox(templates, cellarOrigin, rotation);
            String at = "#" + n + " " + rotation + ": ";
            BoundingBox all = BoundingBox.encapsulating(a, c);
            try {
                BlockPos connector = templates.getOrEmpty(Identifier.parse(CELLAR))
                        .filterBlocks(cellarOrigin, new StructurePlaceSettings().setRotation(rotation), Blocks.JIGSAW).getFirst().pos();
                place(level, armoury, origin, rotation, false);
                if (!level.getBlockState(connector.above()).is(Blocks.SANDSTONE)) problems.add(at + "floor is open without a cellar");
                if (!level.getBlockState(connector.above(2)).is(Blocks.CHEST)) problems.add(at + "no chest without a cellar");

                place(level, cellar, cellarOrigin, rotation, true);
                List<BlockState> split = states(level, c);
                place(level, cellar, cellarOrigin, rotation, false);
                if (!split.equals(states(level, c))) problems.add(at + "chunk parts and whole cellar differ");

                Direction expected = rotation.rotate(Direction.EAST);
                for (int dy = -3; dy <= 1; dy++) {
                    BlockPos p = connector.above(dy);
                    BlockState s = level.getBlockState(p);
                    if (!s.is(Blocks.LADDER) || s.getValue(LadderBlock.FACING) != expected || !s.canSurvive(level, p))
                        problems.add(at + "bad ladder at dy " + dy + ": " + s);
                    BlockState behind = level.getBlockState(p.relative(expected.getOpposite()));
                    if (behind.getBlock() instanceof StairBlock) problems.add(at + "stairs behind the ladder");
                }
                BlockState hatch = level.getBlockState(connector.above(2));
                if (!hatch.is(Blocks.JUNGLE_TRAPDOOR) || hatch.getValue(TrapDoorBlock.FACING) != expected || hatch.getValue(TrapDoorBlock.HALF) != Half.BOTTOM)
                    problems.add(at + "bad hatch " + hatch);
                if (!level.getEntitiesOfClass(ItemEntity.class, AABB.of(all).inflate(2)).isEmpty()) problems.add(at + "something dropped as an item");

                int stairs = 0, cut = 0, chiseled = 0, barrels = 0;
                for (BlockPos p : BlockPos.betweenClosed(c.minX(), c.minY(), c.minZ(), c.maxX(), c.maxY(), c.maxZ())) {
                    BlockState s = level.getBlockState(p);
                    if (s.is(Blocks.CUT_SANDSTONE)) cut++;
                    if (s.is(Blocks.CHISELED_SANDSTONE)) chiseled++;
                    if (s.is(Blocks.JIGSAW)) problems.add(at + "jigsaw left");
                    if (s.is(Blocks.BARREL)) {
                        barrels++;
                        if (!(level.getBlockEntity(p) instanceof RandomizableContainerBlockEntity b) || b.getLootTable() == null)
                            problems.add(at + "barrel without loot table");
                    }
                    // the one stair of the template has the candles on it, inside the walls
                    boolean inWall = p.getX() == c.minX() || p.getX() == c.maxX() || p.getZ() == c.minZ() || p.getZ() == c.maxZ();
                    if (!s.is(Blocks.SMOOTH_SANDSTONE_STAIRS) || !inWall && p.getY() != c.maxY()) continue;
                    stairs++;
                    if (p.getY() == c.maxY()) problems.add(at + "stairs in the roof");
                    BlockPos front = p.relative(s.getValue(StairBlock.FACING).getOpposite());
                    if (!c.isInside(front) || !level.getBlockState(front).isAir()) problems.add(at + "stairs do not face the room: " + s);
                }
                stairCounts.add(stairs);
                if (stairs < 3 || stairs > 4) problems.add(at + stairs + " stairs");
                if (cut < 5 || cut > 10) problems.add(at + cut + " cut sandstone");
                if (chiseled > 3) problems.add(at + chiseled + " chiseled sandstone");
                if (barrels != 6) problems.add(at + barrels + " barrels");
            } finally {
                for (Entity e : level.getEntities((Entity) null, AABB.of(all).inflate(3), e -> !(e instanceof Player))) e.discard();
                int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;
                for (BlockPos p : BlockPos.betweenClosed(all.minX(), all.minY(), all.minZ(), all.maxX(), all.maxY(), all.maxZ()))
                    level.setBlock(p, Blocks.AIR.defaultBlockState(), flags);
            }
        }
        if (stairCounts.size() < 2) problems.add("always the same number of stairs: " + stairCounts);
        helper.assertTrue(problems.isEmpty(), "armoury cellar: " + String.join("; ", problems));
        helper.succeed();
    }
}
