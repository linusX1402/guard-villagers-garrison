package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Territory;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/** What the Remove mode would delete for a given aimed-at block: points first, then the smallest area. */
public sealed interface Removal {
    record OfPost(Post post) implements Removal {}

    record OfPatrolPoint(UUID route, int index, BlockPos pos) implements Removal {}

    record OfArea(AreaEntry entry) implements Removal {}

    /** The whole route, when sneaking over one of its points in Remove mode. */
    record OfRoute(UUID route) implements Removal {}

    /** The route point the crosshair block means (the point's floor or the point's own block), or null. */
    static @Nullable OfPatrolPoint findPoint(Territory territory, int x, int y, int z) {
        for (PatrolRoute route : territory.routes()) {
            for (int i = 0; i < route.points().size(); i++) {
                if (aims(route.points().get(i), x, y, z)) return new OfPatrolPoint(route.id(), i, route.points().get(i));
            }
        }
        return null;
    }

    /** {@code block} is the block the crosshair hit; points stand on top of it, so one above also matches. */
    static @Nullable Removal find(Territory territory, int x, int y, int z) {
        return find(territory, x, y, z, true);
    }

    /**
     * As {@link #find(Territory, int, int, int)}; {@code areas} false leaves areas out (M4-S3: the camp's single area is
     * replaced by drawing a new one, never removed), so only posts and route points are found.
     */
    static @Nullable Removal find(Territory territory, int x, int y, int z, boolean areas) {
        for (Post post : territory.posts()) {
            if (aims(post.pos(), x, y, z)) return new OfPost(post);
        }
        for (PatrolRoute route : territory.routes()) {
            for (int i = 0; i < route.points().size(); i++) {
                if (aims(route.points().get(i), x, y, z)) return new OfPatrolPoint(route.id(), i, route.points().get(i));
            }
        }
        if (!areas) return null;
        AreaEntry best = null;
        double bestVolume = Double.POSITIVE_INFINITY;
        for (AreaEntry entry : territory.areas()) {
            // A flat area is aimed at by its ground: the block above the aimed one (the spot) counts too.
            if (!entry.area().contains(x, y, z) && !entry.area().contains(x, y + 1, z)) continue;
            double volume = volume(entry.area());
            if (volume < bestVolume) {
                best = entry;
                bestVolume = volume;
            }
        }
        return best == null ? null : new OfArea(best);
    }

    private static boolean aims(BlockPos spot, int x, int y, int z) {
        return spot.getX() == x && spot.getZ() == z && (spot.getY() == y || spot.getY() == y + 1);
    }

    static double volume(Area area) {
        return switch (area) {
            case RectArea r -> (double) r.sizeX() * r.sizeY() * r.sizeZ();
            case CircleArea c -> Math.PI * c.radius() * c.radius() * (c.maxY() - c.minY() + 1);
        };
    }
}
