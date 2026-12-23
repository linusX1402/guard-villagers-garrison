package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A named set of areas, posts and patrol routes inside one settlement (and so one dimension). */
public record Territory(UUID id, String name, UUID settlementId, UUID ownerId,
                        List<AreaEntry> areas, List<Post> posts, List<PatrolRoute> routes) {
    /** Saves from before named routes stored one plain {@code patrol} list; it loads as a route with this name. */
    public static final String LEGACY_ROUTE_NAME = "Route 1";

    public static final Codec<Territory> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Territory::id),
            Codec.STRING.fieldOf("name").forGetter(Territory::name),
            UUIDUtil.CODEC.fieldOf("settlement_id").forGetter(Territory::settlementId),
            UUIDUtil.CODEC.fieldOf("owner_id").forGetter(Territory::ownerId),
            AreaEntry.CODEC.listOf().optionalFieldOf("areas", List.of()).forGetter(Territory::areas),
            Post.CODEC.listOf().optionalFieldOf("posts", List.of()).forGetter(Territory::posts),
            PatrolRoute.CODEC.listOf().optionalFieldOf("routes", List.of()).forGetter(Territory::routes),
            // Read-only: never written, so an old save is rewritten in the new shape.
            BlockPos.CODEC.listOf().optionalFieldOf("patrol", List.of()).forGetter(t -> List.of()))
            .apply(i, Territory::migrate));

    public static final StreamCodec<ByteBuf, Territory> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Territory::id,
            ByteBufCodecs.stringUtf8(Limits.NAME_LENGTH), Territory::name,
            UUIDUtil.STREAM_CODEC, Territory::settlementId,
            UUIDUtil.STREAM_CODEC, Territory::ownerId,
            AreaEntry.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.AREAS_PER_TERRITORY)), Territory::areas,
            Post.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.POSTS_PER_TERRITORY)), Territory::posts,
            PatrolRoute.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.ROUTES_PER_TERRITORY)), Territory::routes,
            Territory::new);

    public Territory {
        areas = List.copyOf(areas);
        posts = List.copyOf(posts);
        routes = List.copyOf(routes);
    }

    private static Territory migrate(UUID id, String name, UUID settlementId, UUID ownerId, List<AreaEntry> areas,
                                     List<Post> posts, List<PatrolRoute> routes, List<BlockPos> legacy) {
        if (routes.isEmpty() && !legacy.isEmpty()) {
            // Derived from the territory id, so loading the same save twice gives the same route id.
            UUID routeId = UUID.nameUUIDFromBytes((id + "/route1").getBytes(StandardCharsets.UTF_8));
            routes = List.of(new PatrolRoute(routeId, LEGACY_ROUTE_NAME, legacy));
        }
        return new Territory(id, name, settlementId, ownerId, areas, posts, routes);
    }

    public static Territory create(UUID id, String name, UUID settlementId, UUID ownerId) {
        return new Territory(id, name, settlementId, ownerId, List.of(), List.of(), List.of());
    }

    /** True when any area contains the point. */
    public boolean contains(int x, int y, int z) {
        for (AreaEntry entry : areas) {
            if (entry.area().contains(x, y, z)) return true;
        }
        return false;
    }

    /** Distance to the nearest area; 0 inside any area, infinity when there are no areas. */
    public double distance(int x, int y, int z) {
        double best = Double.POSITIVE_INFINITY;
        for (AreaEntry entry : areas) {
            best = Math.min(best, entry.area().distance(x, y, z));
        }
        return best;
    }

    public Optional<PatrolRoute> route(UUID routeId) {
        for (PatrolRoute route : routes) {
            if (route.id().equals(routeId)) return Optional.of(route);
        }
        return Optional.empty();
    }

    /**
     * Points of the first route, or empty. Only for the board screens until they list every route; new code uses
     * {@link #routes()}.
     */
    @Deprecated
    public List<BlockPos> patrol() {
        return routes.isEmpty() ? List.of() : routes.getFirst().points();
    }

    public Territory withName(String name) {
        return new Territory(id, name, settlementId, ownerId, areas, posts, routes);
    }

    public Territory withAreas(List<AreaEntry> areas) {
        return new Territory(id, name, settlementId, ownerId, areas, posts, routes);
    }

    public Territory withPosts(List<Post> posts) {
        return new Territory(id, name, settlementId, ownerId, areas, posts, routes);
    }

    public Territory withRoutes(List<PatrolRoute> routes) {
        return new Territory(id, name, settlementId, ownerId, areas, posts, routes);
    }
}
