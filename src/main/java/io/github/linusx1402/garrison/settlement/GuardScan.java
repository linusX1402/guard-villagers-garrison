package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.model.Settlement;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Loaded guards inside a box. A box lookup only visits the entity sections it overlaps, where a full-level scan
 * visits every entity of the level; the result for loaded guards inside the box is the same.
 */
public final class GuardScan {
    private GuardScan() {}

    /** Full build height, {@code radius} blocks around {@code centre} on both horizontal axes. */
    public static AABB box(ServerLevel level, BlockPos centre, int radius) {
        return new AABB(centre.getX() - radius, level.getMinY(), centre.getZ() - radius,
                centre.getX() + radius + 1, level.getMaxY() + 1, centre.getZ() + radius + 1);
    }

    public static List<Guard> around(ServerLevel level, BlockPos centre, int radius) {
        return level.getEntitiesOfClass(Guard.class, box(level, centre, radius), Guard::isAlive);
    }

    /** The settlement's own area. */
    public static List<Guard> in(ServerLevel level, Settlement settlement) {
        return around(level, settlement.center(), GarrisonConfig.SETTLEMENT_RADIUS.get() + 1);
    }

    /**
     * The settlement's area plus the distance a guard may be away from its post ({@code maxReturnDistance}): a guard
     * that chased a mob or follows a player is still found. Used where a miss would be a correctness problem.
     */
    public static List<Guard> inWithReturnRange(ServerLevel level, Settlement settlement) {
        return around(level, settlement.center(), reach());
    }

    public static int reach() {
        return GarrisonConfig.SETTLEMENT_RADIUS.get() + GarrisonConfig.MAX_RETURN_DISTANCE.get() + 1;
    }
}
