package io.github.linusx1402.garrison.gametest;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.HorsePens;
import io.github.linusx1402.garrison.worldgen.HorsePens.PieceRef;
import io.github.linusx1402.garrison.worldgen.PieceContext;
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
 * Horse-pen detection on real village starts (pieces only, nothing is placed), plus the {@link PieceContext} hold.
 * The {@code StructureStart.placeInChunk} mixin itself is not exercised: it needs a {@code WorldGenLevel}, and the test
 * level offers none cheaply. {@link PieceContext#ENTERED} is how a later test can prove it applied.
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
        register(event, "horse_pen_context", HorsePenGameTests::context);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 200, 1, true), body));
    }

    private static void context(GameTestHelper helper) {
        helper.assertTrue(PieceContext.current() == null, "no context should be set outside placeInChunk");
        List<PieceRef> outer = List.of(new PieceRef("a", new BoundingBox(0, 0, 0, 1, 1, 1)));
        PieceContext.enter(outer);
        PieceContext.enter(List.of());
        PieceContext.exit();
        helper.assertTrue(PieceContext.current() == outer, "exit should restore the outer context");
        PieceContext.exit();
        helper.assertTrue(PieceContext.current() == null, "last exit should clear the context");
        helper.succeed();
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
                List<BoundingBox> picked = HorsePens.pick(refs, 1);
                helper.assertTrue(picked.size() == Math.min(1, horses), "expected " + Math.min(1, horses) + " picked horse pieces, got "
                        + picked.size() + " in " + where);
                helper.assertTrue(HorsePens.pick(refs, 1).equals(picked), "pick should be deterministic in " + where);
                if (horses == 0) continue;
                withHorse++;
                var pen = HorsePens.penFor(refs, picked.get(0));
                if (pen.isPresent()) {
                    withPen++;
                    BoundingBox p = pen.get();
                    BoundingBox h = picked.get(0);
                    helper.assertTrue(p.minX() <= h.minX() && p.maxX() >= h.maxX() && p.minZ() <= h.minZ() && p.maxZ() >= h.maxZ(),
                            "pen " + p + " should contain the horse piece " + h + " in " + where);
                }
            }
        }
        LOGGER.info("Horse pen starts: {} villages, {} with a horse piece, {} with an enclosing pen, {} zombie villages",
                villages, withHorse, withPen, zombies);
        helper.assertTrue(villages > 0, "no village start could be generated");
        helper.assertTrue(withHorse > 0, "no village rolled a horse piece in " + villages + " starts");
        helper.assertTrue(withPen > 0, "no horse piece had an enclosing pen piece");
        helper.succeed();
    }
}
