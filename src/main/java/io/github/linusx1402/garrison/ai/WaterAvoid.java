package io.github.linusx1402.garrison.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import org.jspecify.annotations.Nullable;

/**
 * Makes water expensive for the path search of a duty trip. Why: vanilla gives water a small malus, so a guard swims
 * straight across a lake on a stroll or patrol. Path searches run on the server thread and one at a time, so the guard
 * whose search is running is held in one field; a mounted guard's search runs for the horse and is matched by its rider.
 */
public final class WaterAvoid {
    /** Vanilla's water malus is 8; twice that makes a land detour of about 16 blocks per wet block worth it. */
    public static final float WATER_MALUS = 16.0F;

    private static @Nullable Mob active;

    private WaterAvoid() {}

    public static void begin(Mob guard) {
        active = guard;
    }

    public static void end() {
        active = null;
    }

    public static boolean applies(Mob searching) {
        Mob guard = active;
        return guard != null && (searching == guard || searching.getControllingPassenger() == guard);
    }

    /** Raises the cost of every wet neighbour node. */
    public static void raise(Node[] neighbors, int count, PathfindingContext context) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < count; i++) {
            Node n = neighbors[i];
            if (n.costMalus < 0.0F || n.costMalus >= WATER_MALUS) continue;
            pos.set(n.x, n.y, n.z);
            if (context.getBlockState(pos).getFluidState().is(FluidTags.WATER)) n.costMalus = WATER_MALUS;
        }
    }
}
