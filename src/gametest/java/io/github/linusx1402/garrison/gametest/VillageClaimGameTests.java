package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.VillageFootprint;
import io.github.linusx1402.garrison.land.VillageFootprint.PieceBox;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.rules.SettlementLevels;
import io.github.linusx1402.garrison.settlement.VillageClaims;
import io.github.linusx1402.garrison.settlement.VillageStarts.Found;
import io.github.linusx1402.garrison.settlement.VillageStarts;
import io.github.linusx1402.garrison.worldgen.HorsePens;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * A village claims its land from a structure start without a desk, guard or player (m2-s4). The start is handed to the
 * package-private seam {@code VillageClaims.handle}; the chunk load event itself only queues.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class VillageClaimGameTests {
    private static final int Z = -1_150_000;

    private VillageClaimGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "village_claim_without_desk", 200, -90_000, Z, VillageClaimGameTests::claimWithoutDesk);
        M3aArena.register(event, "village_claim_second_load_nothing", 200, -92_000, Z, VillageClaimGameTests::secondLoad);
        M3aArena.register(event, "village_claim_auto_detect_off", 200, -94_000, Z, VillageClaimGameTests::autoDetectOff);
        M3aArena.register(event, "village_claim_dissolved", 200, -96_000, Z, VillageClaimGameTests::dissolved);
        M3aArena.register(event, "village_claim_centre_in_claim", 200, -98_000, Z, VillageClaimGameTests::centreInClaim);
        M3aArena.register(event, "village_claim_centre_in_padding", 200, -100_000, Z, VillageClaimGameTests::centreInPadding);
        M3aArena.register(event, "village_claim_zombie_skipped", 200, -102_000, Z, VillageClaimGameTests::zombieSkipped);
        M3aArena.register(event, "village_claim_pending_registered", 200, -104_000, Z, VillageClaimGameTests::pendingRegistered);
        M3aArena.register(event, "village_claim_keeps_distance", 200, -106_000, Z, VillageClaimGameTests::keepsDistance);
        M3aArena.register(event, "village_claim_bell_far_from_sea_level", 200, -108_000, Z, VillageClaimGameTests::bellFarFromSeaLevel);
        M3aArena.register(event, "village_claim_centre_at_ground", 200, -110_000, Z, VillageClaimGameTests::centreAtGroundWithoutBell);
        M3aArena.register(event, "village_claim_through_event", 200, -112_000, Z, VillageClaimGameTests::throughTheEvent);
    }

    /** Block x/z of the chunk corner of the arena. */
    private static int bx(M3aArena a) {
        return (a.corner.getX() >> 4) << 4;
    }

    private static int bz(M3aArena a) {
        return (a.corner.getZ() >> 4) << 4;
    }

    /** First piece around the middle of chunk (0,0); a second one two chunks east; a street between. */
    private static List<PieceBox> boxes(M3aArena a) {
        int x = bx(a), z = bz(a);
        return List.of(new PieceBox(x + 4, z + 4, x + 12, z + 12), new PieceBox(x + 13, z + 7, x + 40, z + 9),
                new PieceBox(x + 36, z + 4, x + 44, z + 12));
    }

    /** The centre handle() works out without a bell: the middle of the first piece at sea level. */
    private static BlockPos centre(M3aArena a) {
        return new BlockPos(bx(a) + 8, a.level.getSeaLevel(), bz(a) + 8);
    }

    private static void cleanUp(M3aArena a) {
        a.onRelease(() -> {
            GarrisonData d = a.data();
            for (Settlement s : new ArrayList<>(d.settlements())) {
                if (s.dimension().equals(a.level.dimension()) && Math.abs(s.center().getX() - bx(a)) < 400
                        && Math.abs(s.center().getZ() - bz(a)) < 400) {
                    d.removeSettlement(s.id());
                }
            }
            d.clearDissolved(a.level.dimension(), centre(a));
        });
    }

    private static void handle(M3aArena a, List<PieceBox> boxes) {
        VillageClaims.handle(a.level, a.data(), a.level.dimension(), LandGeometry.of(centre(a)), boxes);
    }

    private static int villagesNear(M3aArena a) {
        int n = 0;
        for (Settlement s : a.data().settlements()) {
            if (s.dimension().equals(a.level.dimension()) && Math.abs(s.center().getX() - bx(a)) < 400
                    && Math.abs(s.center().getZ() - bz(a)) < 400) n++;
        }
        return n;
    }

    private static void claimWithoutDesk(M3aArena a) {
        cleanUp(a);
        boolean none = a.data().settlementAt(a.level.dimension(), centre(a)).isEmpty();
        a.check(none && a.data().members(java.util.UUID.randomUUID()).isEmpty(), "start: nothing registered yet");
        handle(a, boxes(a));
        Settlement s = a.data().settlementAt(a.level.dimension(), centre(a)).orElse(null);
        a.check(s != null && s.kind() == SettlementKind.VILLAGE, "village registered");
        SettlementLand land = a.data().land(s.id()).orElse(null);
        a.check(land != null && !land.footprintPending(), "footprint applied, not pending");
        a.check(land.chunks().containsAll(VillageFootprint.claim(boxes(a))), "claim covers the structure plus one chunk");
        a.check(land.level() == SettlementLevels.fitting(land.chunks().size(), 0), "level fits the chunks only");
        a.check(a.data().members(s.id()).isEmpty(), "no guard involved");
        a.finish();
    }

    private static void secondLoad(M3aArena a) {
        cleanUp(a);
        handle(a, boxes(a));
        Settlement s = a.data().settlementAt(a.level.dimension(), centre(a)).orElseThrow();
        SettlementLand before = a.data().land(s.id()).orElseThrow();
        int count = villagesNear(a);
        handle(a, boxes(a));
        handle(a, List.of(new PieceBox(bx(a) + 4, bz(a) + 4, bx(a) + 12 + 160, bz(a) + 12)));
        a.check(a.data().land(s.id()).orElseThrow().equals(before), "second load changes nothing");
        a.check(villagesNear(a) == count, "no second settlement");
        a.finish();
    }

    private static void autoDetectOff(M3aArena a) {
        cleanUp(a);
        boolean before = GarrisonConfig.AUTO_DETECT_VILLAGES.get();
        a.onRelease(() -> GarrisonConfig.AUTO_DETECT_VILLAGES.set(before));
        GarrisonConfig.AUTO_DETECT_VILLAGES.set(false);
        handle(a, boxes(a));
        a.check(villagesNear(a) == 0, "autoDetectVillages off registers nothing");
        a.finish();
    }

    private static void dissolved(M3aArena a) {
        cleanUp(a);
        a.data().markDissolved(a.level.dimension(), centre(a).offset(5, 0, -3));
        handle(a, boxes(a));
        a.check(villagesNear(a) == 0, "a dissolved village registers nothing");
        a.finish();
    }

    private static void centreInClaim(M3aArena a) {
        cleanUp(a);
        Settlement other = TestLand.settlement(a.level, SettlementKind.BOARD, centre(a).offset(20, 0, 20), 2);
        SettlementLand before = a.data().land(other.id()).orElseThrow();
        handle(a, boxes(a));
        a.check(villagesNear(a) == 1, "no village registered inside another claim");
        a.check(a.data().land(other.id()).orElseThrow().equals(before), "the other land is untouched");
        a.finish();
    }

    private static void centreInPadding(M3aArena a) {
        cleanUp(a);
        // claim from chunk +1 to +3 around chunk +2: the village centre chunk is its padding
        Settlement other = TestLand.settlement(a.level, SettlementKind.BOARD, centre(a).offset(32, 0, 0), 1);
        SettlementLand before = a.data().land(other.id()).orElseThrow();
        a.check(a.data().paddingSettlementAt(a.level.dimension(), centre(a)).isPresent(), "setup: centre is in the padding");
        handle(a, boxes(a));
        a.check(villagesNear(a) == 1, "no village registered in the padding of another");
        a.check(a.data().land(other.id()).orElseThrow().equals(before), "the other land is untouched");
        a.finish();
    }

    private static void zombieSkipped(M3aArena a) {
        cleanUp(a);
        VillageClaims.handle(a.level, a.data(), a.level.dimension(), LandGeometry.of(centre(a)), new Found(boxes(a), true));
        a.check(villagesNear(a) == 0, "a zombie village is not registered");
        a.finish();
    }

    private static void pendingRegistered(M3aArena a) {
        cleanUp(a);
        // registered first (by the detector): provisional 3x3, pending; a zombie start still gives its footprint
        Settlement s = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), centre(a));
        a.check(a.data().land(s.id()).orElseThrow().footprintPending(), "setup: pending");
        VillageClaims.handle(a.level, a.data(), a.level.dimension(), LandGeometry.of(centre(a)), new Found(boxes(a), true));
        SettlementLand land = a.data().land(s.id()).orElseThrow();
        a.check(villagesNear(a) == 1, "same village, no second settlement");
        a.check(!land.footprintPending() && land.chunks().containsAll(VillageFootprint.claim(boxes(a))), "footprint applied");
        a.finish();
    }

    private static void keepsDistance(M3aArena a) {
        cleanUp(a);
        // a neighbour right where the footprint would reach (chunk +6 .. +8)
        Settlement other = TestLand.settlement(a.level, SettlementKind.BOARD, centre(a).offset(7 * 16, 0, 0), 1);
        SettlementLand before = a.data().land(other.id()).orElseThrow();
        handle(a, boxes(a));
        Settlement s = a.data().settlementAt(a.level.dimension(), centre(a)).orElseThrow();
        SettlementLand land = a.data().land(s.id()).orElseThrow();
        boolean clear = true;
        for (ChunkPos c : land.chunks()) clear &= a.data().chunkFree(a.level.dimension(), c, s.id());
        a.check(clear, "no chunk of the village is owned by or next to the neighbour");
        a.check(a.data().land(other.id()).orElseThrow().equals(before), "the neighbour keeps its land");
        a.check(land.chunks().contains(LandGeometry.of(centre(a))) && LandGeometry.connected(land.chunks()), "village is connected");
        a.finish();
    }

    private static void bellFarFromSeaLevel(M3aArena a) {
        cleanUp(a);
        BlockPos bell = new BlockPos(bx(a) + 9, 150, bz(a) + 9);
        a.level.setBlock(bell, net.minecraft.world.level.block.Blocks.BELL.defaultBlockState(), 3);
        a.onRelease(() -> a.level.setBlock(bell, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3));
        handle(a, boxes(a));
        Settlement s = a.data().settlementAt(a.level.dimension(), bell).orElse(null);
        a.check(s != null && s.center().equals(bell), "the bell, 80 blocks above sea level, is the centre");
        a.finish();
    }

    private static void centreAtGroundWithoutBell(M3aArena a) {
        cleanUp(a);
        handle(a, boxes(a));
        Settlement s = a.data().settlementAt(a.level.dimension(), centre(a)).orElse(null);
        a.check(s != null, "village registered");
        int ground = a.level.getChunkSource().getChunkNow(centre(a).getX() >> 4, centre(a).getZ() >> 4)
                .getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 8, 8);
        a.check(s.center().getY() == ground + 1, "centre y " + s.center().getY() + " should be one above the top block " + ground);
        a.finish();
    }

    /** A real generated village start on a loaded chunk, through the real event, then the server tick. */
    private static void throughTheEvent(M3aArena a) {
        cleanUp(a);
        ServerLevel level = a.level;
        RegistryAccess access = level.registryAccess();
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        RandomState randomState = level.getChunkSource().randomState();
        var sampler = randomState.createClimateSampler(SamplerContext.builder().build());
        Holder<Structure> village = access.lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.VILLAGE_PLAINS);
        ChunkPos base = LandGeometry.of(a.corner);
        StructureStart start = null;
        LevelChunk holder = null;
        for (int dx = -1; dx <= 1 && start == null; dx++) {
            for (int dz = -1; dz <= 1 && start == null; dz++) {
                ChunkPos at = new ChunkPos(base.x() + dx, base.z() + dz);
                StructureStart s = village.value().generate(village, level.dimension(), access, generator, generator.getBiomeSource(),
                        sampler, randomState, level.getStructureTemplateManager(), level.getSeed(), at, level, biome -> true);
                if (s != null && !s.getPieces().isEmpty() && !HorsePens.zombieVillage(HorsePens.refs(s.getPieces()))) {
                    start = s;
                    holder = level.getChunkSource().getChunkNow(at.x(), at.z());
                }
            }
        }
        a.check(start != null && holder != null, "setup: a living village start was generated on a loaded chunk");
        StructureStart placed = start;
        LevelChunk chunk = holder;
        chunk.setStartForStructure(village.value(), placed);
        a.onRelease(() -> {
            Map<Structure, StructureStart> rest = new HashMap<>(chunk.getAllStarts());
            rest.remove(village.value());
            chunk.setAllStarts(rest);
        });
        List<PieceBox> boxes = new ArrayList<>();
        for (StructurePiece p : placed.getPieces()) {
            BoundingBox b = p.getBoundingBox();
            boxes.add(new PieceBox(b.minX(), b.minZ(), b.maxX(), b.maxZ()));
        }
        a.check(villagesNear(a) == 0, "setup: no settlement yet");
        NeoForge.EVENT_BUS.post(new ChunkEvent.Load(chunk, false));
        a.later(10, () -> {
            Settlement s = null;
            for (Settlement o : a.data().settlements()) {
                if (o.dimension().equals(level.dimension()) && VillageStarts.overall(boxes).isInside(o.center().getX(), 0, o.center().getZ())) s = o;
            }
            a.check(s != null && s.kind() == SettlementKind.VILLAGE, "the village was registered through the event and the tick");
            SettlementLand land = a.data().land(s.id()).orElseThrow();
            a.check(!land.footprintPending(), "footprint applied");
            a.check(land.chunks().containsAll(VillageFootprint.claim(boxes)), "claim covers the pieces plus one chunk");
            int count = villagesNear(a);
            NeoForge.EVENT_BUS.post(new ChunkEvent.Load(chunk, false));
            UUID id = s.id();
            a.later(10, () -> {
                a.check(villagesNear(a) == count && a.data().land(id).orElseThrow().equals(land), "a second load changes nothing");
                a.finish();
            });
        });
    }
}
