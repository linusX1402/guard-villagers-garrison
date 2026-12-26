package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * A player's camp (spec Phase 4): one guard area and a few posts around {@code centre}, in the centre's dimension. One
 * per player, saved by owner in {@code GarrisonData}. It is not a territory and belongs to no settlement, so settlement
 * authority and rank rules never apply to it; {@link #view} gives the guard AI a territory-shaped copy that is never saved
 * or registered. Since the camp routes (P3) it also holds at most one patrol route; saves without the field load with none.
 */
public record Camp(UUID id, GlobalPos centre, Area area, List<Post> posts, List<PatrolRoute> routes) {
    /** The name of the in-memory territory view; never shown. */
    public static final String VIEW_NAME = "Camp";

    public static final Codec<Camp> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Camp::id),
            GlobalPos.CODEC.fieldOf("centre").forGetter(Camp::centre),
            Area.CODEC.fieldOf("area").forGetter(Camp::area),
            RosterEntry.skipBad(Post.CODEC).lenientOptionalFieldOf("posts", List.of()).forGetter(Camp::posts),
            RosterEntry.skipBad(PatrolRoute.CODEC).lenientOptionalFieldOf("routes", List.of()).forGetter(Camp::routes))
            .apply(i, Camp::new));

    private record Owned(UUID owner, Camp camp) {
        static final Codec<Owned> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Owned::owner),
                Camp.CODEC.fieldOf("camp").forGetter(Owned::camp)).apply(i, Owned::new));
    }

    /** Camps by owner. An entry that cannot be read is skipped; the others load. */
    public static final Codec<Map<UUID, Camp>> LENIENT_MAP = RosterEntry.skipBad(Owned.CODEC).xmap(list -> {
        Map<UUID, Camp> out = new LinkedHashMap<>();
        list.forEach(o -> out.put(o.owner(), o.camp()));
        return out;
    }, map -> {
        List<Owned> out = new ArrayList<>();
        map.forEach((owner, camp) -> out.add(new Owned(owner, camp)));
        return out;
    });

    public Camp {
        posts = List.copyOf(posts);
        routes = List.copyOf(routes);
    }

    /** A camp without routes. */
    public Camp(UUID id, GlobalPos centre, Area area, List<Post> posts) {
        this(id, centre, area, posts, List.of());
    }

    /** The routes with their shown names ("Camp route n" when unnamed), as the territory view and the screens show them. */
    private List<PatrolRoute> shownRoutes() {
        List<PatrolRoute> out = new ArrayList<>();
        for (int i = 0; i < routes.size(); i++) {
            PatrolRoute r = routes.get(i);
            String shown = CampRoutes.shown(r.name(), i);
            out.add(shown.equals(r.name()) ? r : new PatrolRoute(r.id(), shown, r.points(), r.join()));
        }
        return out;
    }

    /**
     * True when another post or a route of this camp already has {@code name} (compared like {@link Names#folded}).
     * {@code except}, the post or route being renamed, is left out; blank stored post names are ignored; a route counts
     * with its shown name ("Camp route 1" when it has none).
     */
    public boolean nameTaken(String name, @org.jetbrains.annotations.Nullable UUID except) {
        String key = Names.folded(name);
        if (posts.stream().anyMatch(p -> !p.id().equals(except) && !p.name().isBlank() && Names.folded(p.name()).equals(key))) return true;
        for (int i = 0; i < routes.size(); i++) {
            PatrolRoute r = routes.get(i);
            if (!r.id().equals(except) && Names.folded(CampRoutes.shown(r.name(), i)).equals(key)) return true;
        }
        // The default names of the route slots not drawn yet are reserved, so a post cannot take the name the route gets later.
        for (int i = routes.size(); i < io.github.linusx1402.garrison.rules.CampRules.MAX_ROUTES; i++) {
            if (Names.folded(CampRoutes.shown(null, i)).equals(key)) return true;
        }
        return false;
    }

    public ResourceKey<Level> dimension() {
        return centre.dimension();
    }

    public Camp withArea(Area area) {
        return new Camp(id, centre, area, posts, routes);
    }

    public Camp withPosts(List<Post> posts) {
        return new Camp(id, centre, area, posts, routes);
    }

    public Camp withRoutes(List<PatrolRoute> routes) {
        return new Camp(id, centre, area, posts, routes);
    }

    public Optional<PatrolRoute> route(UUID routeId) {
        return routes.stream().filter(r -> r.id().equals(routeId)).findFirst();
    }

    public Optional<Post> post(UUID postId) {
        return posts.stream().filter(p -> p.id().equals(postId)).findFirst();
    }

    /** The id of the camp's single area in {@link #view}; derived from the camp id, so it stays the same across redraws. */
    public UUID areaId() {
        return UUID.nameUUIDFromBytes((id + "/area").getBytes(StandardCharsets.UTF_8));
    }

    /**
     * The camp as a territory for the guard AI (areas, posts, routes). Its id is the camp id and its settlement id is
     * the camp id too: it names no settlement. Never saved or registered.
     */
    public Territory view(UUID owner) {
        return new Territory(id, VIEW_NAME, id, owner, List.of(new AreaEntry(areaId(), area)), posts, shownRoutes());
    }
}
