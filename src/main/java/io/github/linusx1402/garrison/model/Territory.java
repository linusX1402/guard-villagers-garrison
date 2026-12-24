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
        posts = List.copyOf(posts);
        routes = List.copyOf(routes);
        areas = withDefaultNames(List.copyOf(areas), posts, routes);
    }

    /**
     * Every area without a name gets the smallest free "Area n", in list order. A territory never holds an unnamed
     * area, so saves from before area names get default names when they load.
     */
    private static List<AreaEntry> withDefaultNames(List<AreaEntry> areas, List<Post> posts, List<PatrolRoute> routes) {
        if (areas.stream().noneMatch(a -> a.name().isBlank())) return areas;
        List<String> used = new java.util.ArrayList<>();
        // Blank areas still waiting do not reserve their positional names; posts and routes count as shown.
        for (AreaEntry a : areas) if (!a.name().isBlank()) used.add(a.name());
        for (int p = 0; p < posts.size(); p++) used.add(shown(POST_PREFIX, posts.get(p).name(), p));
        for (int r = 0; r < routes.size(); r++) used.add(shown(ROUTE_PREFIX, routes.get(r).name(), r));
        List<AreaEntry> named = new java.util.ArrayList<>(areas);
        for (int i = 0; i < named.size(); i++) {
            if (!named.get(i).name().isBlank()) continue;
            String name = Names.lowestFree(AREA_PREFIX, used);
            used.add(name);
            named.set(i, named.get(i).withName(name));
        }
        return List.copyOf(named);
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

    /** Default names of new areas, posts and routes: "Area n", "Post n", "Route n". Stored as data, not translated. */
    public static final String AREA_PREFIX = "Area";
    public static final String POST_PREFIX = "Post";
    public static final String ROUTE_PREFIX = "Route";

    /** What {@code name} is shown as at 1-based position {@code index + 1}: itself, or "prefix n" when blank. */
    public static String shown(String prefix, @org.jetbrains.annotations.Nullable String name, int index) {
        return name == null || name.isBlank() ? prefix + " " + (index + 1) : name;
    }

    /** The names of all areas, posts and routes as shown (blank ones as "prefix n"): the territory's one namespace. */
    public List<String> shownNames() {
        List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < areas.size(); i++) out.add(shown(AREA_PREFIX, areas.get(i).name(), i));
        for (int i = 0; i < posts.size(); i++) out.add(shown(POST_PREFIX, posts.get(i).name(), i));
        for (int i = 0; i < routes.size(); i++) out.add(shown(ROUTE_PREFIX, routes.get(i).name(), i));
        return out;
    }

    /** "prefix n" for the smallest n no area, post or route of this territory is called (ignoring case). */
    public String defaultName(String prefix) {
        return Names.lowestFree(prefix, shownNames());
    }

    /**
     * True when an area, post or route of this territory other than {@code except} already has this name. Names are
     * compared like {@link Names#folded}: one case-insensitive namespace per territory.
     */
    public boolean nameTaken(String name, @org.jetbrains.annotations.Nullable UUID except) {
        String key = Names.folded(name);
        return areas.stream().anyMatch(a -> !a.id().equals(except) && !a.name().isBlank() && Names.folded(a.name()).equals(key))
                || posts.stream().anyMatch(p -> !p.id().equals(except) && !p.name().isBlank() && Names.folded(p.name()).equals(key))
                || routes.stream().anyMatch(r -> !r.id().equals(except) && !r.name().isBlank() && Names.folded(r.name()).equals(key));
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
     * The route a patrol guard with {@code routeId} really walks: its own when that has at least two points, else the
     * first such route; empty when there is none.
     */
    public Optional<PatrolRoute> walkedRoute(Optional<UUID> routeId) {
        return routeId.flatMap(this::route).filter(r -> r.points().size() >= 2)
                .or(() -> routes.stream().filter(r -> r.points().size() >= 2).findFirst());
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
