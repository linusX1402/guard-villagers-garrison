package io.github.linusx1402.garrison.settlement;

import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.ai.village.poi.PoiManager;

/**
 * The village points of interest of a place, for villages without a structure. Same reading as the outline branch's
 * {@code OutlineCollector.villagePois}: {@link PoiManager#getInRange} reads the POI records of sections that already
 * exist and does nothing for chunks that were never generated. It does not load or generate a chunk. Server thread only.
 */
public final class VillagePois {
    private VillagePois() {}

    /** Positions of all village POIs (any occupancy) within {@code reach} blocks (horizontal only: the height of {@code centre} is ignored) of {@code centre}, sorted x, z, y. */
    public static List<BlockPos> villagePois(ServerLevel level, BlockPos centre, int reach) {
        long reachSqr = (long) reach * reach;
        return level.getPoiManager()
                .getInSquare(type -> type.is(PoiTypeTags.VILLAGE), centre, reach, PoiManager.Occupancy.ANY)
                .map(record -> record.getPos().immutable())
                .filter(p -> {
                    long dx = p.getX() - centre.getX();
                    long dz = p.getZ() - centre.getZ();
                    return dx * dx + dz * dz <= reachSqr;
                })
                .sorted(Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ).thenComparingInt(BlockPos::getY))
                .toList();
    }
}
