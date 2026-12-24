package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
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
    private static final int SEARCH_RADIUS = 64;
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
        // A dissolved village stays unregistered until a player uses a board there (findOrRegisterFresh).
        if (data.isDissolved(dimension, centre.get(), GarrisonConfig.SETTLEMENT_RADIUS.get())) {
            NO_VILLAGE.rememberEmpty(dimension, chunkX, chunkZ, now, GarrisonConfig.NO_VILLAGE_CACHE_TICKS.get());
            return Optional.empty();
        }
        Settlement settlement = data.registerSettlement(SettlementKind.VILLAGE, dimension, centre.get());
        SettlementNaming.refresh(level.getServer(), settlement);
        invalidateNoVillage(dimension, settlement.center());
        return Optional.of(settlement);
    }

    /**
     * Like {@link #findOrRegister} but never trusts a remembered "no village here": a board placed inside a village
     * must join it and not found a BOARD settlement. Known settlements are answered without a search as before. Registers
     * the village even with {@code autoDetectVillages} off: a player founded it with the board, which is not automatic.
     *
     * <p>Only a village whose centre covers {@code pos} (within {@code settlementRadius}) is answered or registered: a
     * village found farther away, or a known settlement that covers the village but not {@code pos}, gives empty, so a
     * board is never joined to it silently (the board resolver then asks; DECISIONS.md, Settlements).
     */
    public static Optional<Settlement> findOrRegisterFresh(ServerLevel level, BlockPos pos) {
        GarrisonData data = GarrisonData.get(level.getServer());
        ResourceKey<Level> dimension = level.dimension();
        int radius = GarrisonConfig.SETTLEMENT_RADIUS.get();
        Optional<Settlement> known = data.settlementAt(dimension, pos, radius);
        if (known.isPresent()) return known;
        invalidateNoVillage(dimension, pos);
        Optional<BlockPos> centre = villageCentre(level, pos);
        if (centre.isEmpty()) {
            NO_VILLAGE.rememberEmpty(dimension, pos.getX() >> 4, pos.getZ() >> 4, level.getGameTime(), GarrisonConfig.NO_VILLAGE_CACHE_TICKS.get());
            return Optional.empty();
        }
        double dx = centre.get().getX() - pos.getX();
        double dz = centre.get().getZ() - pos.getZ();
        // A settlement already covering the village centre does not cover pos (checked above): don't join it here.
        if (Math.sqrt(dx * dx + dz * dz) > radius || data.settlementAt(dimension, centre.get(), radius).isPresent()) {
            return Optional.empty();
        }
        // A player uses a board here: that may bring a dissolved village back.
        data.clearDissolved(dimension, centre.get(), radius);
        Settlement settlement = data.registerSettlement(SettlementKind.VILLAGE, dimension, centre.get(), radius);
        SettlementNaming.refresh(level.getServer(), settlement);
        invalidateNoVillage(dimension, settlement.center());
        return Optional.of(settlement);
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
