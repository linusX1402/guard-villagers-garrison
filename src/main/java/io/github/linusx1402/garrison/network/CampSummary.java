package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.rules.CampRules;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The viewer's own camp for the Personal Guards screen (the map of M4-S5 draws it): the centre with its dimension, the
 * area, the posts and the camp limits. Never another player's camp.
 */
public record CampSummary(GlobalPos centre, Area area, List<Post> posts, List<PatrolRoute> routes, int maxRadius, int maxPosts) {
    public CampSummary {
        posts = posts.size() > CampInfo.MAX_POSTS ? List.copyOf(posts.subList(0, CampInfo.MAX_POSTS)) : List.copyOf(posts);
        routes = routes.size() > CampRules.MAX_ROUTES ? List.copyOf(routes.subList(0, CampRules.MAX_ROUTES)) : List.copyOf(routes);
    }

    public static final StreamCodec<ByteBuf, CampSummary> STREAM_CODEC = StreamCodec.composite(
            GlobalPos.STREAM_CODEC, CampSummary::centre,
            Area.STREAM_CODEC, CampSummary::area,
            Post.STREAM_CODEC.apply(ByteBufCodecs.list(CampInfo.MAX_POSTS)), CampSummary::posts,
            PatrolRoute.STREAM_CODEC.apply(ByteBufCodecs.list(CampRules.MAX_ROUTES)), CampSummary::routes,
            ByteBufCodecs.VAR_INT, CampSummary::maxRadius,
            ByteBufCodecs.VAR_INT, CampSummary::maxPosts,
            CampSummary::new);

    /** A summary without routes. */
    public CampSummary(GlobalPos centre, Area area, List<Post> posts, int maxRadius, int maxPosts) {
        this(centre, area, posts, List.of(), maxRadius, maxPosts);
    }

    public static CampSummary of(Camp camp, int maxRadius, int maxPosts) {
        return new CampSummary(camp.centre(), camp.area(), camp.posts(), camp.routes(), maxRadius, maxPosts);
    }
}
