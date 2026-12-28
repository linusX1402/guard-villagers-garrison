package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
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
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The plains armoury's lime_wool entrance marker: placed like the village pools place it (legacy element with the pool's
 * processor list), no lime_wool is left (it becomes dirt_path or grass_block), and the three guard markers give three guards.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ArmouryMarkerGameTests {
    private static final int CHUNKS = 4;

    private ArmouryMarkerGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "armoury_plains_marker");
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 20_000, 1, true), ArmouryMarkerGameTests::run));
    }

    private static void run(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(12000, 0, 9000);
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
        BlockPos pos = new BlockPos(cx * 16 + 17, ground - 1, cz * 16 + 17);
        var templates = level.getStructureTemplateManager();
        var processors = level.registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST)
                .getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, Identifier.parse(VillagePieces.processorsFor("plains", "armoury"))));
        helper.assertTrue(VillagePieces.processorsFor("plains", "armoury").equals(GarrisonMod.MOD_ID + ":armoury_plains"), "plains armoury processor list");
        StructurePoolElement element = StructurePoolElement.legacy(GarrisonMod.MOD_ID + ":village/plains/armoury", processors)
                .apply(StructureTemplatePool.Projection.RIGID);
        BoundingBox box = element.getBoundingBox(templates, pos, Rotation.NONE);
        BoundingBox site = box.inflatedBy(4);
        for (BlockPos p : BlockPos.betweenClosed(site.minX(), ground - 8, site.minZ(), site.maxX(), site.maxY() + 4, site.maxZ()))
            level.setBlock(p, p.getY() < ground ? Blocks.DIRT.defaultBlockState() : Blocks.AIR.defaultBlockState(), 2);
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
            for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                BoundingBox chunkBB = new BoundingBox(x * 16, level.getMinY(), z * 16, x * 16 + 15, level.getMaxY(), z * 16 + 15);
                element.place(templates, level, level.structureManager(), level.getChunkSource().getGenerator(), pos, pos,
                        Rotation.NONE, chunkBB, RandomSource.create(pos.asLong()), LiquidSettings.APPLY_WATERLOGGING, false);
            }
        }
        int wool = 0, path = 0, grass = 0;
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            var s = level.getBlockState(p);
            if (BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().equals("minecraft:lime_wool")) wool++;
            else if (s.is(Blocks.DIRT_PATH)) path++;
            else if (s.is(Blocks.GRASS_BLOCK) && p.getY() == pos.getY()) grass++;
        }
        var template = templates.getOrEmpty(Identifier.parse(GarrisonMod.MOD_ID + ":village/plains/armoury"));
        int guards = level.getEntitiesOfClass(Guard.class, AABB.of(box).inflate(1)).size();
        AABB area = AABB.of(site.inflatedBy(2));
        level.getEntitiesOfClass(Villager.class, area).forEach(Entity::discard);
        level.getEntitiesOfClass(Guard.class, area).forEach(Entity::discard);
        helper.assertTrue(wool == 0, "plains armoury left " + wool + " lime_wool");
        helper.assertTrue(path + grass > 0, "plains armoury entrance strip has neither dirt_path nor grass");
        helper.assertTrue(GuardSpawns.markerCount(template) == 3, "plains armoury template has " + GuardSpawns.markerCount(template) + " guard markers, needs 3");
        helper.assertTrue(guards == 3, "plains armoury should have 3 guards, has " + guards);
    }
}
