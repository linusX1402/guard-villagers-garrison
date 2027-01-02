package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.ArmouryVillagers;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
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
 * Armoury villagers: each style's armoury, placed as worldgen places it (legacy element with the style's processors),
 * gets 1 to 3 adult, unemployed, persistent villagers next to its guards; barracks and towers get none; and placing
 * the armoury chunk by chunk gives the same villagers as one big box.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ArmouryVillagerGameTests {
    private static final List<String> STYLES = List.of("plains", "desert", "savanna", "taiga", "snowy");
    private static final int CHUNKS = 4;

    private ArmouryVillagerGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        for (int i = 0; i < STYLES.size(); i++) {
            String style = STYLES.get(i);
            int index = i;
            Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "armoury_villagers_" + style);
            event.registerTest(id, new GarrisonGameTests.LambdaTest(
                    new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 20_000, 1, true),
                    helper -> run(helper, style, index)));
        }
    }

    private static void run(GameTestHelper helper, String style, int index) {
        ServerLevel level = helper.getLevel();
        // a far site of its own, so no other test's entities are near
        BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(6000 + 300 * index, 0, 6000);
        int cx = corner.getX() >> 4, cz = corner.getZ() >> 4;
        force(level, cx, cz, true);
        BlockPos probe = new BlockPos(cx * 16 + 8, corner.getY(), cz * 16 + 8);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(probe)
                        && level.isPositionEntityTicking(probe.offset(CHUNKS * 16 - 16, 0, CHUNKS * 16 - 16)), "site chunks tick"))
                .thenExecute(() -> {
                    try {
                        check(helper, level, style, cx, cz);
                    } finally {
                        force(level, cx, cz, false);
                    }
                    helper.succeed();
                });
    }

    private static void force(ServerLevel level, int cx, int cz, boolean forced) {
        for (int x = -1; x <= CHUNKS; x++) for (int z = -1; z <= CHUNKS; z++) level.setChunkForced(cx + x, cz + z, forced);
    }

    private static void check(GameTestHelper helper, ServerLevel level, String style, int cx, int cz) {
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, cx * 16 + 8, cz * 16 + 8);
        // not chunk aligned, so the armoury spans several chunks
        BlockPos armouryAt = new BlockPos(cx * 16 + 9, ground, cz * 16 + 9);

        // chunk by chunk, as worldgen does it
        BoundingBox box = place(level, style, BuildingLootGameTests.templateNames(style, List.of("armoury")).get(0), armouryAt, true);
        List<Villager> byChunk = villagers(level, box);
        int chunks = (box.maxX() >> 4) - (box.minX() >> 4) + 1;
        chunks *= (box.maxZ() >> 4) - (box.minZ() >> 4) + 1;
        helper.assertTrue(chunks > 1, style + " armoury should span several chunks for this test, spans " + chunks);
        assertArmoury(helper, level, style + " armoury (chunk by chunk)", box, byChunk);
        discardAll(level, box);

        // one box for the whole piece at the same origin: the same villagers
        place(level, style, BuildingLootGameTests.templateNames(style, List.of("armoury")).get(0), armouryAt, false);
        List<Villager> whole = villagers(level, box);
        assertArmoury(helper, level, style + " armoury (one box)", box, whole);
        helper.assertTrue(whole.size() == byChunk.size(), style + " armoury gave " + byChunk.size() + " villagers chunk by chunk but "
                + whole.size() + " in one box");
        List<BlockPos> a = byChunk.stream().map(Entity::blockPosition).sorted().toList();
        List<BlockPos> b = whole.stream().map(Entity::blockPosition).sorted().toList();
        helper.assertTrue(a.equals(b), style + " armoury villagers stand on different spots: " + a + " vs " + b);
        discardAll(level, box);

        for (String other : BuildingLootGameTests.templateNames(style, List.of("barracks", "guard_tower"))) {
            BoundingBox otherBox = place(level, style, other, armouryAt.offset(0, 0, 0), false);
            helper.assertTrue(villagers(level, otherBox).isEmpty(), style + " " + other + " should get no armoury villagers");
            discardAll(level, otherBox);
        }
    }

    private static void assertArmoury(GameTestHelper helper, ServerLevel level, String what, BoundingBox box, List<Villager> villagers) {
        helper.assertTrue(villagers.size() >= ArmouryVillagers.MIN && villagers.size() <= ArmouryVillagers.MAX,
                what + " should have 1 to 3 villagers, has " + villagers.size());
        for (Villager v : villagers) {
            helper.assertTrue(!v.isBaby(), what + ": villager is a baby");
            helper.assertTrue(v.getVillagerData().profession().is(VillagerProfession.NONE),
                    what + ": villager has profession " + v.getVillagerData().profession());
            helper.assertTrue(v.isPersistenceRequired(), what + ": villager is not persistent");
        }
        int guards = level.getEntitiesOfClass(Guard.class, AABB.of(box.inflatedBy(2))).size();
        int wanted = what.startsWith("plains") ? 3 : 2; // the plains armoury has 3 guard markers
        helper.assertTrue(guards == wanted, what + " should still have its " + wanted + " guards, has " + guards);
    }

    private static List<Villager> villagers(ServerLevel level, BoundingBox box) {
        return level.getEntitiesOfClass(Villager.class, AABB.of(box.inflatedBy(2)), v -> v.entityTags().contains(ArmouryVillagers.TAG));
    }

    private static void discardAll(ServerLevel level, BoundingBox box) {
        AABB area = AABB.of(box.inflatedBy(2));
        level.getEntitiesOfClass(Villager.class, area).forEach(Entity::discard);
        level.getEntitiesOfClass(Guard.class, area).forEach(Entity::discard);
    }

    /** Places a garrison building like the village pools do; per chunk box when {@code byChunk}, else one big box. */
    private static BoundingBox place(ServerLevel level, String style, String type, BlockPos pos, boolean byChunk) {
        var templates = level.getStructureTemplateManager();
        var processors = level.registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST)
                .getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, Identifier.parse(VillagePieces.processorsFor(style, type))));
        String location = GarrisonMod.MOD_ID + ":village/" + style + "/" + type;
        StructurePoolElement element = StructurePoolElement.legacy(location, processors).apply(StructureTemplatePool.Projection.RIGID);
        BoundingBox box = element.getBoundingBox(templates, pos, Rotation.NONE);
        if (!byChunk) {
            placeIn(level, element, pos, box.inflatedBy(1));
            return box;
        }
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) {
            for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) {
                placeIn(level, element, pos, new BoundingBox(x * 16, level.getMinY(), z * 16, x * 16 + 15, level.getMaxY(), z * 16 + 15));
            }
        }
        return box;
    }

    private static void placeIn(ServerLevel level, StructurePoolElement element, BlockPos pos, BoundingBox chunkBB) {
        element.place(level.getStructureTemplateManager(), level, level.structureManager(), level.getChunkSource().getGenerator(), pos, pos,
                Rotation.NONE, chunkBB, RandomSource.create(pos.asLong()), LiquidSettings.APPLY_WATERLOGGING, false);
    }
}
