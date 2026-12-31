package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Finds the settlement around a point and registers villages the first time they are seen. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class SettlementDetector {
    /** Chunks where the last village search found nothing; see {@link NoVillageCache}. */
    private static final NoVillageCache NO_VILLAGE = new NoVillageCache();
    static final int SEARCH_RADIUS = 64;
    /** The search radius in chunk sections, the unit of vanilla's village distance. */
    private static final int CLOSE_SECTIONS = SEARCH_RADIUS / 16;

    private SettlementDetector() {}

    /**
     * Reads point-of-interest data only, so it never loads or generates chunks. With {@code autoDetectVillages} off it
     * answers known settlements only and never registers a village.
     */
    public static Optional<Settlement> findOrRegister(ServerLevel level, BlockPos pos) {
        return find(level, pos, GarrisonConfig.AUTO_DETECT_VILLAGES.get());
    }

    private static Optional<Settlement> find(ServerLevel level, BlockPos pos, boolean mayRegister) {
        GarrisonData data = GarrisonData.get(level.getServer());
        ResourceKey<Level> dimension = level.dimension();
        Optional<Settlement> known = data.settlementAt(dimension, pos);
        if (known.isPresent() || !mayRegister) return known;
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        long now = level.getGameTime();
        if (NO_VILLAGE.isKnownEmpty(dimension, chunkX, chunkZ, now)) return Optional.empty();
        Optional<BlockPos> centre = villageCentre(level, pos);
        if (centre.isEmpty()) {
            NO_VILLAGE.rememberEmpty(dimension, chunkX, chunkZ, now, GarrisonConfig.NO_VILLAGE_CACHE_TICKS.get());
            return Optional.empty();
        }
        // The village may be registered already while pos lies on land it does not claim yet (a pending village owns its
        // provisional 3x3 only): answer that village and never register a second one.
        Optional<Settlement> registered = registeredVillage(level, data, pos, centre.get());
        if (registered.isPresent()) {
            Optional<Settlement> village = registered.filter(s -> s.kind() == SettlementKind.VILLAGE);
            // A BOARD settlement on the centre: no village can be registered there, so do not search again at once.
            if (village.isEmpty()) NO_VILLAGE.rememberEmpty(dimension, chunkX, chunkZ, now, GarrisonConfig.NO_VILLAGE_CACHE_TICKS.get());
            return village;
        }
        // A dissolved village stays unregistered until a player uses a board there (findOrRegisterFresh).
        if (isDissolved(level, data, dimension, centre.get()) || !canClaim(data, dimension, centre.get())) {
            NO_VILLAGE.rememberEmpty(dimension, chunkX, chunkZ, now, GarrisonConfig.NO_VILLAGE_CACHE_TICKS.get());
            return Optional.empty();
        }
        return Optional.of(register(level, data, centre.get()));
    }

    /**
     * Like {@link #findOrRegister} but never trusts a remembered "no village here": a board placed inside a village
     * must join it and not found a BOARD settlement. Known settlements are answered without a search as before. Registers
     * the village even with {@code autoDetectVillages} off: a player founded it with the board, which is not automatic.
     *
     * <p>Answers only a settlement that holds {@code pos}'s chunk in its claim, or a village (already registered or found
     * here) whose claim or padding holds it. Padding means the board resolver offers joining. A village centre in another
     * settlement's claim or padding, or a desk farther out, gives empty: a board is never joined to it silently
     * (DECISIONS.md, Settlements).
     */
    public static Optional<Settlement> findOrRegisterFresh(ServerLevel level, BlockPos pos) {
        GarrisonData data = GarrisonData.get(level.getServer());
        ResourceKey<Level> dimension = level.dimension();
        Optional<Settlement> known = data.settlementAt(dimension, pos);
        if (known.isPresent()) return known;
        invalidateNoVillage(dimension, pos);
        Optional<BlockPos> centre = villageCentre(level, pos);
        if (centre.isEmpty()) {
            NO_VILLAGE.rememberEmpty(dimension, pos.getX() >> 4, pos.getZ() >> 4, level.getGameTime(), GarrisonConfig.NO_VILLAGE_CACHE_TICKS.get());
            return Optional.empty();
        }
        Optional<Settlement> registered = registeredVillage(level, data, pos, centre.get());
        if (registered.isPresent()) {
            // The same village, or another settlement on its centre chunk (not joined silently).
            return registered.filter(s -> s.kind() == SettlementKind.VILLAGE && reaches(data, s, pos));
        }
        if (!canClaim(data, dimension, centre.get())) return Optional.empty();
        // A player uses a board here: that may bring a dissolved village back, but only if the village would claim or pad
        // the desk's chunk. Otherwise nothing changes (no mark cleared, nothing registered).
        if (!LandGeometry.inPaddingOrClaim(VillageClaims.plannedLand(level, data, centre.get()), LandGeometry.of(pos))) {
            return Optional.empty();
        }
        data.removeDissolved(dimension, dissolvedMarks(level, data, dimension, centre.get()));
        Settlement settlement = register(level, data, centre.get());
        return Optional.of(settlement).filter(s -> reaches(data, s, pos));
    }

    /**
     * The dissolved marks that make a village at {@code centre} count as dissolved: the ones in or next to its chunk, plus
     * the ones inside a loaded start covering the centre, or without such a start the ones within {@link #SEARCH_RADIUS}.
     * {@code clearDissolved} for a desk removes exactly these.
     */
    static List<BlockPos> dissolvedMarks(ServerLevel level, GarrisonData data, ResourceKey<Level> dimension, BlockPos centre) {
        var box = VillageStarts.startsAround(level, LandGeometry.of(centre))
                .map(f -> VillageStarts.overall(f.boxes()))
                .filter(b -> centre.getX() >= b.minX() && centre.getX() <= b.maxX() && centre.getZ() >= b.minZ() && centre.getZ() <= b.maxZ());
        return data.dissolvedMarks(dimension, centre, box.orElse(null), SEARCH_RADIUS);
    }

    private static boolean isDissolved(ServerLevel level, GarrisonData data, ResourceKey<Level> dimension, BlockPos centre) {
        return !dissolvedMarks(level, data, dimension, centre).isEmpty();
    }

    /** The settlement that already owns the village at {@code centre}: claims its centre chunk or its start covers it. */
    private static Optional<Settlement> registeredVillage(ServerLevel level, GarrisonData data, BlockPos pos, BlockPos centre) {
        Optional<Settlement> byClaim = data.settlementAt(level.dimension(), centre);
        if (byClaim.isPresent()) return byClaim;
        Optional<Settlement> byStart = VillageStarts.startsAround(level, LandGeometry.of(pos))
                .flatMap(f -> VillageClaims.villageIn(data, level.dimension(), VillageStarts.overall(f.boxes())));
        if (byStart.isPresent()) return byStart;
        // A pending village owns its provisional 3x3 only, and the centre found here depends on where the search started:
        // until its land is known, a centre this close is the same village.
        return data.settlementsWithin(level.dimension(), centre, SEARCH_RADIUS).stream()
                .filter(s -> s.kind() == SettlementKind.VILLAGE)
                .filter(s -> data.land(s.id()).filter(SettlementLand::footprintPending).isPresent()).findFirst();
    }

    /** No claim and no padding of another settlement on the centre chunk: a village there could not get land. */
    private static boolean canClaim(GarrisonData data, ResourceKey<Level> dimension, BlockPos centre) {
        return data.paddingSettlementAt(dimension, centre).isEmpty() && data.settlementAt(dimension, centre).isEmpty();
    }

    private static boolean reaches(GarrisonData data, Settlement settlement, BlockPos pos) {
        return data.zoneAt(settlement.dimension(), pos, settlement.id()) != Zone.NONE;
    }

    private static Settlement register(ServerLevel level, GarrisonData data, BlockPos centre) {
        Settlement settlement = data.registerSettlement(SettlementKind.VILLAGE, level.dimension(), centre);
        VillageClaims.tryNow(level, data, settlement);
        SettlementNaming.refresh(level.getServer(), settlement);
        invalidateNoVillage(level.dimension(), settlement.center());
        return settlement;
    }

    /** Forgets every remembered "no village here" (tests change the world behind the detector's back). */
    public static void clearNoVillageCache() {
        NO_VILLAGE.clear();
    }

    /** A settlement appeared or a bell was placed: "no village here" answers near it are no longer trusted. */
    public static void invalidateNoVillage(ResourceKey<Level> dimension, BlockPos at) {
        NO_VILLAGE.invalidateNear(dimension, at.getX() >> 4, at.getZ() >> 4, CLOSE_SECTIONS + 1);
    }

    @SubscribeEvent
    static void onBellPlaced(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getPlacedBlock().is(Blocks.BELL)) {
            invalidateNoVillage(level.dimension(), event.getPos());
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        NO_VILLAGE.clear();
    }

    private static Optional<BlockPos> villageCentre(ServerLevel level, BlockPos pos) {
        // Collected before any village check: reading the records is what feeds vanilla's village distance map.
        List<PoiRecord> records = level.getPoiManager()
                .getInRange(type -> type.is(PoiTypeTags.VILLAGE), pos, SEARCH_RADIUS, PoiManager.Occupancy.ANY).toList();
        Optional<BlockPos> bell = records.stream()
                .filter(r -> r.getPoiType().value() == PoiTypes.MEETING.value())
                .map(PoiRecord::getPos).filter(level::isVillage)
                .min(Comparator.comparingDouble(p -> p.distSqr(pos)));
        if (bell.isPresent() || !level.isCloseToVillage(pos, CLOSE_SECTIONS)) return bell;

        List<BlockPos> occupied = records.stream().filter(PoiRecord::isOccupied).map(PoiRecord::getPos).toList();
        if (occupied.isEmpty()) return Optional.empty();
        double x = 0;
        double y = 0;
        double z = 0;
        for (BlockPos p : occupied) {
            x += p.getX();
            y += p.getY();
            z += p.getZ();
        }
        int n = occupied.size();
        return Optional.of(BlockPos.containing(x / n, y / n, z / n));
    }
}
