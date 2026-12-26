package io.github.linusx1402.garrison.gametest;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.MountedSpawnSpot;
import io.github.linusx1402.garrison.worldgen.HorsePens;
import io.github.linusx1402.garrison.worldgen.HorsePens.PieceRef;
import java.util.List;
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
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import org.slf4j.Logger;

/**
 * Horse-pen detection on real village starts (pieces only, nothing is placed). Placing them, and with it the
 * {@code StructureStart.placeInChunk} mixin, is covered by {@link MountedSpawnGameTests}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class HorsePenGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<ResourceKey<Structure>> VILLAGES = List.of(BuiltinStructures.VILLAGE_PLAINS,
            BuiltinStructures.VILLAGE_DESERT, BuiltinStructures.VILLAGE_SAVANNA, BuiltinStructures.VILLAGE_TAIGA,
            BuiltinStructures.VILLAGE_SNOWY);
    private static final int STARTS = 24;

    private HorsePenGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "horse_pen_detection", HorsePenGameTests::detection);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 200, 1, true), body));
    }

    private static void detection(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        RegistryAccess access = level.registryAccess();
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        RandomState randomState = level.getChunkSource().randomState();
        var sampler = randomState.createClimateSampler(SamplerContext.builder().build());
        Registry<Structure> structures = access.lookupOrThrow(Registries.STRUCTURE);

        int villages = 0;
        int withHorse = 0;
        int withPen = 0;
        int zombies = 0;
        int inReach = 0;
        for (int s = 0; s < VILLAGES.size(); s++) {
            Holder<Structure> village = structures.getOrThrow(VILLAGES.get(s));
            for (int i = 0; i < STARTS; i++) {
                ChunkPos chunk = new ChunkPos(3000 + s * 400 + (i % 6) * 40, -4000 + (i / 6) * 40);
                StructureStart start = village.value().generate(village, level.dimension(), access, generator,
                        generator.getBiomeSource(), sampler, randomState, level.getStructureTemplateManager(), level.getSeed(),
                        chunk, level, biome -> true);
                if (start == null || start.getPieces().isEmpty()) continue;
                villages++;
                List<PieceRef> refs = HorsePens.refs(start.getPieces());
                String where = VILLAGES.get(s).identifier() + " at " + chunk;

                boolean zombie = refs.stream().anyMatch(r -> r.templateId() != null && r.templateId().contains("/zombie/"));
                helper.assertTrue(HorsePens.zombieVillage(refs) == zombie, "zombie flag wrong in " + where);
                if (zombie) zombies++;

                long horses = refs.stream().filter(r -> HorsePens.isHorsePiece(r.templateId())).count();
                List<BoundingBox> picked = HorsePens.pens(refs, 1);
                helper.assertTrue(picked.size() == Math.min(1, horses), "expected " + Math.min(1, horses) + " picked pens, got "
                        + picked.size() + " in " + where);
                helper.assertTrue(HorsePens.pens(refs, 1).equals(picked), "pens should be deterministic in " + where);
                if (horses == 0) continue;
                withHorse++;
                BoundingBox h = refs.stream().filter(r -> HorsePens.isHorsePiece(r.templateId())).findFirst().orElseThrow().box();
                var pen = HorsePens.penFor(refs, h);
                if (pen.isPresent()) {
                    withPen++;
                    BoundingBox p = pen.get();
                    helper.assertTrue(p.minX() <= h.minX() && p.maxX() >= h.maxX() && p.minZ() <= h.minZ() && p.maxZ() >= h.maxZ(),
                            "pen " + p + " should contain the horse piece " + h + " in " + where);
                }
                if (!zombie && MountedSpawnSpot.ownerChunk(picked.get(0), HorsePens.openGround(refs),
                        GarrisonConfig.MOUNTED_SPAWN_SEARCH_RADIUS.get()).isPresent()) {
                    inReach++;
                }
            }
        }
        LOGGER.info("Horse pen starts: {} villages, {} with a horse piece, {} with an enclosing pen, {} zombie villages, {} healthy pens with open ground in reach",
                villages, withHorse, withPen, zombies, inReach);
        helper.assertTrue(villages > 0, "no village start could be generated");
        helper.assertTrue(withHorse > 0, "no village rolled a horse piece in " + villages + " starts");
        helper.assertTrue(withPen > 0, "no horse piece had an enclosing pen piece");
        helper.assertTrue(inReach > 0, "no horse pen had a street or town centre in reach");
        helper.succeed();
    }
}
