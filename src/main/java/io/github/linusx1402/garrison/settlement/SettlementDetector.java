package io.github.linusx1402.garrison.settlement;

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

/** Finds the settlement around a point and registers villages the first time they are seen. */
public final class SettlementDetector {
    private static final int SEARCH_RADIUS = 64;
    /** The search radius in chunk sections, the unit of vanilla's village distance. */
    private static final int CLOSE_SECTIONS = SEARCH_RADIUS / 16;

    private SettlementDetector() {}

    /** Reads point-of-interest data only, so it never loads or generates chunks. */
    public static Optional<Settlement> findOrRegister(ServerLevel level, BlockPos pos) {
        GarrisonData data = GarrisonData.get(level.getServer());
        ResourceKey<Level> dimension = level.dimension();
        Optional<Settlement> known = data.settlementAt(dimension, pos);
        if (known.isPresent()) return known;
        return villageCentre(level, pos).map(c -> data.registerSettlement(SettlementKind.VILLAGE, dimension, c));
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
