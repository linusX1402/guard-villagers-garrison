package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.TemplateBlocks;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The ground of the savanna armoury, placed like the village pools place it: about 10% of its coarse dirt is left out, so
 * the terrain's own block stays (podzol stands in for it here), or grass where the terrain has no ground. Everything
 * around the building at ground level stays as it was.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SavannaArmouryGameTests {
    private static final int CHUNKS = 4;
    /** Placements, half of them on solid ground and half over a hole: 10 coarse dirt cells each. */
    private static final int PLACEMENTS = 24;

    private SavannaArmouryGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "armoury_savanna_ground");
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 20_000, 1, true), SavannaArmouryGameTests::run));
    }

    private static void run(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(12000, 0, 9600);
        int cx = corner.getX() >> 4, cz = corner.getZ() >> 4;
        force(level, cx, cz, true);
        BlockPos probe = new BlockPos(cx * 16 + 8, corner.getY(), cz * 16 + 8);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(probe)
                        && level.isPositionEntityTicking(probe.offset(CHUNKS * 16 - 16, 0, CHUNKS * 16 - 16)), "site chunks tick"))
                .thenExecute(() -> {
                    try {
                        check(helper, level, cx, cz);
                    } finally {
                        force(level, cx, cz, false);
                    }
                    helper.succeed();
                });
    }

    private static void force(ServerLevel level, int cx, int cz, boolean forced) {
        for (int x = -1; x <= CHUNKS; x++) for (int z = -1; z <= CHUNKS; z++) level.setChunkForced(cx + x, cz + z, forced);
    }

    private static void check(GameTestHelper helper, ServerLevel level, int cx, int cz) {
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, cx * 16 + 8, cz * 16 + 8);
        var templates = level.getStructureTemplateManager();
        var processors = level.registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST)
                .getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, Identifier.parse(VillagePieces.processorsFor("savanna", "armoury"))));
        String id = GarrisonMod.MOD_ID + ":village/savanna/armoury";
        StructurePoolElement element = StructurePoolElement.legacy(id, processors).apply(StructureTemplatePool.Projection.RIGID);
        var template = templates.getOrEmpty(Identifier.parse(id));

        int cells = 0, kept = 0, replaced = 0;
        for (int i = 0; i < PLACEMENTS; i++) {
            boolean hole = i % 2 == 1;
            Block terrain = hole ? Blocks.AIR : Blocks.PODZOL, wanted = hole ? Blocks.GRASS_BLOCK : Blocks.PODZOL;
            // the chances are seeded by position, so every placement needs its own cells
            BlockPos pos = new BlockPos(cx * 16 + 17 + i % 6, ground - 1, cz * 16 + 17 + i / 6);
            Rotation rotation = Rotation.values()[i / 2 % 4];
            BoundingBox box = element.getBoundingBox(templates, pos, rotation);
            BoundingBox site = box.inflatedBy(2);
            for (BlockPos p : BlockPos.betweenClosed(site.minX(), pos.getY() - 1, site.minZ(), site.maxX(), site.maxY(), site.maxZ())) {
                Block block = p.getY() < pos.getY() ? Blocks.DIRT : p.getY() == pos.getY() ? terrain : Blocks.AIR;
                level.setBlock(p, block.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            }
            for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                BoundingBox chunkBB = new BoundingBox(x * 16, level.getMinY(), z * 16, x * 16 + 15, level.getMaxY(), z * 16 + 15);
                element.place(templates, level, level.structureManager(), level.getChunkSource().getGenerator(), pos, pos,
                        rotation, chunkBB, RandomSource.create(pos.asLong()), LiquidSettings.APPLY_WATERLOGGING, false);
            }
            level.getEntitiesOfClass(Entity.class, AABB.of(site), e -> !(e instanceof Player)).forEach(Entity::discard);

            Map<BlockPos, BlockState> built = TemplateBlocks.world(template, pos, rotation);
            for (BlockPos p : BlockPos.betweenClosed(site.minX(), pos.getY(), site.minZ(), site.maxX(), pos.getY(), site.maxZ())) {
                BlockState planned = built.get(p), now = level.getBlockState(p);
                String at = " at " + p.toShortString() + " in placement " + i + ", found " + now;
                if (planned == null) {
                    helper.assertTrue(now.is(terrain), "terrain around the savanna armoury changed" + at);
                } else if (planned.is(Blocks.COARSE_DIRT)) {
                    cells++;
                    if (now.is(Blocks.COARSE_DIRT)) kept++;
                    else if (now.is(wanted)) replaced++;
                    else helper.fail("coarse dirt should stay or become " + wanted + at);
                }
            }
        }
        helper.assertTrue(cells == PLACEMENTS * 10, "expected " + PLACEMENTS * 10 + " coarse dirt cells, got " + cells);
        // 10% of 240 is 24, standard deviation 4.6
        helper.assertTrue(replaced >= 5 && replaced <= 48, "about 10% of the coarse dirt should be left out: " + replaced + " of " + cells + ", kept " + kept);
    }
}
