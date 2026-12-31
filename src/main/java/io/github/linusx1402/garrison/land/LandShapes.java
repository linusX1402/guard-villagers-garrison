package io.github.linusx1402.garrison.land;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Territory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** Pure checks of territory shapes against claimed chunks. Height is ignored. */
public final class LandShapes {
    private LandShapes() {}

    /** Chunks the footprint touches: a rectangle's block box; a circle: chunks within its radius (edge inclusive). */
    public static Set<ChunkPos> chunksOf(Area area) {
        Set<ChunkPos> out = new HashSet<>();
        switch (area) {
            case RectArea r -> addBox(out, r.minX(), r.minZ(), r.maxX(), r.maxZ());
            case CircleArea c -> {
                long r2 = (long) c.radius() * c.radius();
                Set<ChunkPos> box = new HashSet<>();
                addBox(box, c.centerX() - c.radius(), c.centerZ() - c.radius(), c.centerX() + c.radius(), c.centerZ() + c.radius());
                for (ChunkPos p : box) {
                    long nx = Math.max(Math.max(p.getMinBlockX() - c.centerX(), c.centerX() - p.getMaxBlockX()), 0);
                    long nz = Math.max(Math.max(p.getMinBlockZ() - c.centerZ(), c.centerZ() - p.getMaxBlockZ()), 0);
                    if (nx * nx + nz * nz <= r2) out.add(p);
                }
            }
        }
        return out;
    }

    private static void addBox(Set<ChunkPos> out, int minX, int minZ, int maxX, int maxZ) {
        for (int x = Math.min(minX, maxX) >> 4; x <= Math.max(minX, maxX) >> 4; x++) {
            for (int z = Math.min(minZ, maxZ) >> 4; z <= Math.max(minZ, maxZ) >> 4; z++) out.add(new ChunkPos(x, z));
        }
    }

    /** True when every chunk the area touches is claimed. */
    public static boolean inside(Area area, Set<ChunkPos> claimed) {
        return claimed.containsAll(chunksOf(area));
    }

    public static boolean inside(BlockPos pos, Set<ChunkPos> claimed) {
        return claimed.contains(LandGeometry.of(pos));
    }

    /** Chunks of all areas, posts and patrol points of the territory. */
    public static Set<ChunkPos> chunksOf(Territory t) {
        Set<ChunkPos> out = new HashSet<>();
        for (AreaEntry a : t.areas()) out.addAll(chunksOf(a.area()));
        for (Post p : t.posts()) out.add(LandGeometry.of(p.pos()));
        for (PatrolRoute r : t.routes()) {
            for (BlockPos p : r.points()) out.add(LandGeometry.of(p));
        }
        return out;
    }

    /** Ids of the territory's areas, posts and routes that have any part outside the claim. */
    public static List<UUID> outside(Territory t, Set<ChunkPos> claimed) {
        List<UUID> out = new ArrayList<>();
        for (AreaEntry a : t.areas()) if (!inside(a.area(), claimed)) out.add(a.id());
        for (Post p : t.posts()) if (!inside(p.pos(), claimed)) out.add(p.id());
        for (PatrolRoute r : t.routes()) if (routeOutside(r, claimed)) out.add(r.id());
        return out;
    }

    /** True when any patrol point of the route lies outside the claim. */
    public static boolean routeOutside(PatrolRoute route, Set<ChunkPos> claimed) {
        for (BlockPos p : route.points()) if (!inside(p, claimed)) return true;
        return false;
    }
}
