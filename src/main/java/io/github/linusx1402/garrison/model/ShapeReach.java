package io.github.linusx1402.garrison.model;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.config.LiveConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;

/**
 * How far from its centre a settlement's shapes (areas, posts, patrol points) may lie, in horizontal blocks. The pure
 * methods take every number as a parameter so server, snapshot, client preview and unit tests share one rule; only
 * {@link #of} and {@link #ofKind} read the live config.
 */
public final class ShapeReach {
    private ShapeReach() {}

    /** Naturally generated villages reach {@code settlementRadius + villageMargin}; board settlements {@code boardReach}. */
    public static int reach(SettlementKind kind, int settlementRadius, int villageMargin, int boardReach) {
        return kind == SettlementKind.VILLAGE ? settlementRadius + villageMargin : boardReach;
    }

    /** The reach of a kind with the live config values (the defaults when no config is loaded). */
    public static int ofKind(SettlementKind kind) {
        return reach(kind, LiveConfig.get(GarrisonConfig.SETTLEMENT_RADIUS), LiveConfig.get(GarrisonConfig.VILLAGE_SHAPE_MARGIN),
                LiveConfig.get(GarrisonConfig.BOARD_SHAPE_REACH));
    }

    public static int of(Settlement settlement) {
        return ofKind(settlement.kind());
    }

    /** Horizontal distance from (cx, cz) to the farthest point of the area: far corner of a rectangle, far edge of a circle. */
    public static double farthest(Area area, long cx, long cz) {
        return switch (area) {
            case RectArea r -> Math.hypot(Math.max(Math.abs(r.minX() - cx), Math.abs(r.maxX() - cx)),
                    Math.max(Math.abs(r.minZ() - cz), Math.abs(r.maxZ() - cz)));
            case CircleArea c -> Math.hypot(c.centerX() - cx, c.centerZ() - cz) + c.radius();
        };
    }

    /** Horizontal distance from the centre to a spot. */
    public static double distance(BlockPos pos, BlockPos centre) {
        return Math.hypot(pos.getX() - centre.getX(), pos.getZ() - centre.getZ());
    }

    /** True when any point of the route lies farther than {@code reach} from the centre. */
    public static boolean routeBeyond(PatrolRoute route, BlockPos centre, int reach) {
        for (BlockPos p : route.points()) if (distance(p, centre) > reach) return true;
        return false;
    }

    /** Ids of the territory's areas, posts and routes that have any part farther than {@code reach} from the centre. */
    public static List<UUID> beyond(Territory t, BlockPos centre, int reach) {
        List<UUID> out = new ArrayList<>();
        for (AreaEntry a : t.areas()) if (farthest(a.area(), centre.getX(), centre.getZ()) > reach) out.add(a.id());
        for (Post p : t.posts()) if (distance(p.pos(), centre) > reach) out.add(p.id());
        for (PatrolRoute r : t.routes()) if (routeBeyond(r, centre, reach)) out.add(r.id());
        return out;
    }
}
