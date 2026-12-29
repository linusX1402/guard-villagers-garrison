package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.FootprintApplication;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.land.VillageFootprint;
import io.github.linusx1402.garrison.land.VillageFootprint.PieceBox;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.rules.SettlementLevels;
import io.github.linusx1402.garrison.settlement.VillageStarts.Found;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * A village has its claim, level and padding without any desk, guard or player. When a chunk with a village structure
 * start loads it is queued; a few entries per tick are then registered (if new) and get their footprint.
 *
 * <p>Nothing here loads or generates a chunk: no ticket, no forceload, no {@code getBlockState}/{@code getChunk} that
 * can load. World accesses: (1) the chunk load event reads {@code getAllStarts()} of the chunk it is given and the
 * (immutable) registry; (2) {@code getChunkSource().getChunkNow(x, z)} and {@code hasChunk(x, z)} return null/false for a
 * chunk that is not loaded and never start a load; (3) {@code PoiManager.getInSquare} (x/z only) reads POI records of sections that
 * exist on disk or in memory and does nothing for ungenerated chunks (see {@link VillagePois}); (4) the loaded centre
 * chunk's {@code getAllReferences()}. Everything else is {@link GarrisonData}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class VillageClaims {
    static final int QUEUE_MAX = 256;
    static final int PER_TICK = 2;
    /** Same reach as the detector's village search. */
    private static final int POI_REACH = 64;
    /** Block distance that covers any other point of the chunk of a dissolved centre (diagonal 22.6). */
    private static final int SAME_CHUNK_BLOCKS = 23;

    private record Key(ResourceKey<Level> dimension, long chunk) {}

    private static final ClaimQueue<Key> QUEUE = new ClaimQueue<>(QUEUE_MAX);

    private VillageClaims() {}

    // ---- events ---------------------------------------------------------------------------------------------

    /** Trivial on purpose: reads the chunk's starts and queues a key. May run on any thread; the queue is synchronized. */
    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ChunkAccess chunk = event.getChunk();
        if (VillageStarts.holdsVillageStart(level.registryAccess(), chunk)) {
            QUEUE.offer(new Key(level.dimension(), chunk.getPos().pack()));
        }
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (QUEUE.size() == 0) return;
        MinecraftServer server = event.getServer();
        GarrisonData data = GarrisonData.get(server);
        for (Key key : QUEUE.poll(PER_TICK)) {
            ServerLevel level = server.getLevel(key.dimension());
            if (level == null) continue;
            ChunkPos pos = ChunkPos.unpack(key.chunk());
            ChunkAccess chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk == null) continue; // gone again; the next load queues it again
            VillageStarts.startIn(level.registryAccess(), chunk).ifPresent(found -> handle(level, data, key.dimension(), pos, found));
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        QUEUE.clear();
    }

    // ---- handling -------------------------------------------------------------------------------------------

    /** Test seam (public: GameTests live in another package) for a start of a living village. */
    public static void handle(ServerLevel level, GarrisonData data, ResourceKey<Level> dimension, ChunkPos chunk, List<PieceBox> boxes) {
        handle(level, data, dimension, chunk, new Found(boxes, false));
    }

    /**
     * Registers the village of the start if it is new and allowed, then applies its footprint if it is pending. A village
     * already known with settled land changes nothing.
     */
    public static void handle(ServerLevel level, GarrisonData data, ResourceKey<Level> dimension, ChunkPos chunk, Found found) {
        if (found.boxes().isEmpty()) return;
        BoundingBox overall = VillageStarts.overall(found.boxes());
        Optional<Settlement> known = villageIn(data, dimension, overall);
        if (known.isPresent()) {
            applyFootprint(data, known.get(), found.boxes());
            return;
        }
        if (!GarrisonConfig.AUTO_DETECT_VILLAGES.get() || found.zombie()) return;
        BlockPos centre = centreOf(level, found.boxes().get(0), found.firstMinY());
        // The detector's dissolved list is by block position; any point of the same chunk counts as the same village.
        if (data.isDissolved(dimension, centre, SAME_CHUNK_BLOCKS)) return;
        // Another settlement's claim or padding on the centre chunk: no village is registered, so it never gets a
        // second owner's land or an empty claim. A later load or the detector retries once that has changed.
        if (data.settlementAt(dimension, centre).isPresent() || data.paddingSettlementAt(dimension, centre).isPresent()) return;
        Settlement settlement = data.registerSettlement(SettlementKind.VILLAGE, dimension, centre);
        SettlementDetector.invalidateNoVillage(dimension, centre);
        // registerSettlement answers the owner if the centre chunk was claimed after all: never apply our footprint to it.
        if (settlement.kind() != SettlementKind.VILLAGE || !contains(overall, settlement.center())) return;
        applyFootprint(data, settlement, found.boxes());
    }

    /**
     * For the detector (m2-s6) after it registered a village: apply the footprint now from a loaded start; stay pending
     * if the start is not loaded but the centre chunk says there is one; claim from the POIs if the loaded centre chunk
     * has no village reference (a village built by players).
     */
    public static void tryNow(ServerLevel level, GarrisonData data, Settlement settlement) {
        if (settlement.kind() != SettlementKind.VILLAGE) return;
        Optional<SettlementLand> land = data.land(settlement.id());
        if (land.isPresent() && !land.get().footprintPending()) return;
        ChunkPos centreChunk = LandGeometry.of(settlement.center());
        Optional<Found> start = VillageStarts.startsAround(level, centreChunk)
                .filter(f -> contains(VillageStarts.overall(f.boxes()), settlement.center()));
        if (start.isPresent()) {
            applyFootprint(data, settlement, start.get().boxes());
            return;
        }
        ChunkAccess chunk = level.getChunkSource().getChunkNow(centreChunk.x(), centreChunk.z());
        if (chunk == null || VillageStarts.centreChunkReferencesVillage(level.registryAccess(), chunk)) return;
        List<BlockPos> pois = new ArrayList<>(VillagePois.villagePois(level, settlement.center(), POI_REACH));
        pois.add(settlement.center());
        apply(data, settlement, VillageFootprint.claimFromPois(pois));
    }

    private static void applyFootprint(GarrisonData data, Settlement settlement, List<PieceBox> boxes) {
        apply(data, settlement, VillageFootprint.claim(boxes));
    }

    private static void apply(GarrisonData data, Settlement settlement, Set<ChunkPos> claim) {
        SettlementLand current = data.land(settlement.id())
                .orElseGet(() -> new SettlementLand(settlement.id(), SettlementLevel.OUTPOST, Set.of(), true));
        if (!current.footprintPending()) return;
        SettlementLand next = FootprintApplication.apply(current, LandGeometry.of(settlement.center()), claim,
                data.members(settlement.id()).size(), c -> !data.chunkFree(settlement.dimension(), c, settlement.id()),
                SettlementLevels.table());
        data.setLand(next);
    }

    private static Optional<Settlement> villageIn(GarrisonData data, ResourceKey<Level> dimension, BoundingBox overall) {
        for (Settlement s : data.settlements()) {
            if (s.dimension().equals(dimension) && s.kind() == SettlementKind.VILLAGE && contains(overall, s.center())) {
                return Optional.of(s);
            }
        }
        return Optional.empty();
    }

    private static boolean contains(BoundingBox box, BlockPos p) {
        return p.getX() >= box.minX() && p.getX() <= box.maxX() && p.getZ() >= box.minZ() && p.getZ() <= box.maxZ();
    }

    /**
     * The bell inside the first piece if all its chunks are loaded (nearest to the middle horizontally; its height does not
     * matter, getInSquare filters x and z only), else the middle of the piece at ground level: the surface of the loaded
     * chunk (heightmap without leaves), or the piece's lowest y + 1 when that chunk is not loaded. Never loads a chunk.
     */
    private static BlockPos centreOf(ServerLevel level, PieceBox first, int firstMinY) {
        int midX = (first.minX() + first.maxX()) >> 1;
        int midZ = (first.minZ() + first.maxZ()) >> 1;
        boolean loaded = true;
        for (int cx = first.minX() >> 4; cx <= first.maxX() >> 4; cx++) {
            for (int cz = first.minZ() >> 4; cz <= first.maxZ() >> 4; cz++) {
                loaded &= level.getChunkSource().hasChunk(cx, cz);
            }
        }
        if (loaded) {
            int reach = Math.max(first.maxX() - first.minX(), first.maxZ() - first.minZ()) / 2 + 2;
            Optional<BlockPos> bell = level.getPoiManager()
                    .getInSquare(type -> type.is(PoiTypes.MEETING), new BlockPos(midX, 0, midZ), reach, PoiManager.Occupancy.ANY)
                    .map(r -> r.getPos().immutable())
                    .filter(p -> p.getX() >= first.minX() && p.getX() <= first.maxX() && p.getZ() >= first.minZ() && p.getZ() <= first.maxZ())
                    .min(java.util.Comparator.comparingLong(p -> {
                        long dx = p.getX() - midX;
                        long dz = p.getZ() - midZ;
                        return dx * dx + dz * dz;
                    }));
            if (bell.isPresent()) return bell.get();
        }
        ChunkAccess chunk = level.getChunkSource().getChunkNow(midX >> 4, midZ >> 4);
        int y = chunk != null ? chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, midX & 15, midZ & 15)
                : firstMinY != Integer.MIN_VALUE ? firstMinY + 1 : level.getSeaLevel();
        return new BlockPos(midX, y, midZ);
    }
}
