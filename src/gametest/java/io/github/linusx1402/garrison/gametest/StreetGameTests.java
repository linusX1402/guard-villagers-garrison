package io.github.linusx1402.garrison.gametest;

import com.mojang.datafixers.util.Pair;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.GarrisonQuota;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Stream;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

/**
 * Garrison streets: the pools as {@code VillagePieces} leaves them after server start, and village starts generated in
 * the test level (pieces only, nothing is placed) that must respect the per-village cap.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StreetGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<String> STYLES = List.of("plains", "desert", "savanna", "taiga", "snowy");
    private static final List<ResourceKey<Structure>> VILLAGES = List.of(BuiltinStructures.VILLAGE_PLAINS,
            BuiltinStructures.VILLAGE_DESERT, BuiltinStructures.VILLAGE_SAVANNA, BuiltinStructures.VILLAGE_TAIGA,
            BuiltinStructures.VILLAGE_SNOWY);
    /** Village starts generated per style. */
    private static final int STARTS = 24;

    private StreetGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "street_pools", StreetGameTests::streetPools);
        register(event, "street_village_cap", StreetGameTests::villageCap);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 200, 1, true), body));
    }

    private static void streetPools(GameTestHelper helper) {
        Registry<StructureTemplatePool> pools = helper.getLevel().registryAccess().lookupOrThrow(Registries.TEMPLATE_POOL);
        for (String style : STYLES) {
            StructureTemplatePool garrison = pools.getValue(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/" + style + "/garrison"));
            helper.assertTrue(garrison != null, "garrison pool for " + style + " should exist");
            List<String> buildings = garrison.getTemplates().stream().map(p -> VillagePieces.templateId(p.getFirst())).toList();
            // the buildings that exist for this style: only plains and desert have a stable
            List<String> types = BuildingLootGameTests.templateNames(style, List.of("barracks", "guard_tower", "armoury", "stable")).stream()
                    .filter(type -> helper.getLevel().getStructureTemplateManager()
                            .get(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/" + style + "/" + type)).isPresent())
                    .toList();
            int wanted = style.equals("plains") ? 5 : style.equals("desert") ? 4 : 3;
            helper.assertTrue(types.size() == wanted, style + " should have " + wanted + " building templates, has " + types);
            helper.assertTrue(buildings.size() == wanted, style + " garrison pool should hold " + wanted + " buildings, has " + buildings);
            for (String type : types) {
                helper.assertTrue(buildings.contains(GarrisonMod.MOD_ID + ":village/" + style + "/" + type),
                        style + " garrison pool should hold the " + type + ", has " + buildings);
            }
            helper.assertTrue(garrison.getFallback().is(Identifier.withDefaultNamespace("empty")),
                    style + " garrison pool should fall back to nothing (a house must not take the lot of a garrison building)");

            List<String> streets = ids(pools, Identifier.withDefaultNamespace("village/" + style + "/streets"));
            for (String street : VillagePieces.STREETS) {
                helper.assertTrue(streets.contains(GarrisonMod.MOD_ID + ":village/" + style + "/streets/" + street),
                        style + " street pool should hold " + street);
            }
            List<String> houses = ids(pools, Identifier.withDefaultNamespace("village/" + style + "/houses"));
            helper.assertTrue(houses.stream().noneMatch(StreetGameTests::isGarrison),
                    style + " house pool should hold no garrison element");
            for (String zombiePool : List.of("zombie/streets", "zombie/houses")) {
                List<String> zombie = ids(pools, Identifier.withDefaultNamespace("village/" + style + "/" + zombiePool));
                helper.assertTrue(zombie.stream().noneMatch(StreetGameTests::isGarrison),
                        style + " " + zombiePool + " pool should hold no garrison element");
            }
        }
        helper.succeed();
    }

    private static List<String> ids(Registry<StructureTemplatePool> pools, Identifier id) {
        StructureTemplatePool pool = pools.getValue(id);
        if (pool == null) throw new IllegalStateException("missing pool " + id);
        return pool.getTemplates().stream().map(Pair::getFirst).map(VillagePieces::templateId).toList();
    }

    private static boolean isGarrison(String id) {
        return id != null && id.startsWith(GarrisonMod.MOD_ID + ":");
    }

    private static boolean insideXZ(BoundingBox inner, BoundingBox outer) {
        return inner.minX() >= outer.minX() && inner.maxX() <= outer.maxX() && inner.minZ() >= outer.minZ() && inner.maxZ() <= outer.maxZ();
    }

    /**
     * Generates village starts for each style and checks every village: no type twice, at most three buildings,
     * buildings only where there is a garrison street, and every garrison street with exactly one building (no empty
     * garrison streets). Also requires that the garrison shows up at all.
     */
    private static void villageCap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RegistryAccess access = level.registryAccess();
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        RandomState randomState = level.getChunkSource().randomState();
        var sampler = randomState.createClimateSampler(SamplerContext.builder().build());
        Registry<Structure> structures = access.lookupOrThrow(Registries.STRUCTURE);

        int villages = 0;
        int[] byCount = new int[4];
        int streetsTotal = 0;
        for (int s = 0; s < VILLAGES.size(); s++) {
            Holder<Structure> village = structures.getOrThrow(VILLAGES.get(s));
            for (int i = 0; i < STARTS; i++) {
                ChunkPos chunk = new ChunkPos(1000 + s * 400 + (i % 6) * 40, -2000 + (i / 6) * 40);
                StructureStart start = village.value().generate(village, level.dimension(), access, generator,
                        generator.getBiomeSource(), sampler, randomState, level.getStructureTemplateManager(), level.getSeed(),
                        chunk, level, biome -> true);
                if (start == null || start.getPieces().isEmpty()) continue;
                villages++;

                Map<String, Integer> types = new HashMap<>();
                int streets = 0;
                List<BoundingBox> streetBoxes = new ArrayList<>();
                List<BoundingBox> buildingBoxes = new ArrayList<>();
                for (StructurePiece piece : start.getPieces()) {
                    if (!(piece instanceof PoolElementStructurePiece pooled)) continue;
                    StructurePoolElement element = pooled.getElement();
                    GarrisonQuota.Classified c = GarrisonQuota.classify(VillagePieces.templateId(element));
                    if (c.kind() == GarrisonQuota.Kind.BUILDING) {
                        types.merge(c.type(), 1, Integer::sum);
                        buildingBoxes.add(pooled.getBoundingBox());
                    } else if (c.kind() == GarrisonQuota.Kind.STREET) {
                        streets++;
                        streetBoxes.add(pooled.getBoundingBox());
                    }
                }
                String where = VILLAGES.get(s).identifier() + " at " + chunk;
                // a street's buildings attach inside its own box, so every street must hold exactly one building box
                for (BoundingBox street : streetBoxes) {
                    long held = buildingBoxes.stream().filter(b -> insideXZ(b, street)).count();
                    helper.assertTrue(held == 1, "garrison street " + street + " in " + where + " holds " + held + " garrison buildings");
                }
                int buildings = types.values().stream().mapToInt(Integer::intValue).sum();
                helper.assertTrue(types.values().stream().allMatch(n -> n == 1), "duplicate garrison type in " + where + ": " + types);
                helper.assertTrue(buildings <= 3, "more than 3 garrison buildings in " + where);
                helper.assertTrue(streets <= 3, "more than 3 garrison streets in " + where + ": " + streets);
                helper.assertTrue(buildings == 0 || streets > 0, "garrison building without a garrison street in " + where);
                byCount[buildings]++;
                streetsTotal += streets;
            }
        }
        LOGGER.info("Garrison village starts: {} villages, buildings 0/1/2/3 = {}/{}/{}/{}, {} garrison streets",
                villages, byCount[0], byCount[1], byCount[2], byCount[3], streetsTotal);
        helper.assertTrue(villages > 0, "no village start could be generated");
        helper.assertTrue(byCount[1] + byCount[2] + byCount[3] > 0, "no village got a garrison building");
        helper.succeed();
    }
}
