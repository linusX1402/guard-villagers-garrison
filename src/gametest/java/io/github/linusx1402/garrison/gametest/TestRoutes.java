package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Territory;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;

/** Builds the single-route territories most game tests need. */
public final class TestRoutes {
    /** One route called "Route 1" with these points and no join; no route at all for an empty list. */
    public static List<PatrolRoute> of(List<BlockPos> points) {
        return points.isEmpty() ? List.of() : List.of(new PatrolRoute(UUID.randomUUID(), Territory.LEGACY_ROUTE_NAME, points));
    }

    private TestRoutes() {}
}
