package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.rules.CampRules;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * M4-S3, part of {@link OrdersTerritoryPayload}: the viewer's own camp for the orders scroll (never another player's),
 * the camp limits the client preview checks against, and whether the scroll has the camp selected. {@link #NONE} when
 * the viewer has no camp.
 */
public record CampInfo(Optional<Camp> camp, int maxRadius, int maxPosts, boolean selected) {
    /** List cap for posts on the wire: the top of the {@code campMaxPosts} config range. */
    public static final int MAX_POSTS = 8;

    public static final CampInfo NONE = new CampInfo(Optional.empty(), 0, 0, false);

    static final StreamCodec<ByteBuf, Camp> CAMP_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Camp::id,
            GlobalPos.STREAM_CODEC, Camp::centre,
            Area.STREAM_CODEC, Camp::area,
            Post.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_POSTS)), Camp::posts,
            PatrolRoute.STREAM_CODEC.apply(ByteBufCodecs.list(CampRules.MAX_ROUTES)), Camp::routes,
            Camp::new);

    public static final StreamCodec<ByteBuf, CampInfo> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.optional(CAMP_CODEC), CampInfo::camp,
            ByteBufCodecs.VAR_INT, CampInfo::maxRadius,
            ByteBufCodecs.VAR_INT, CampInfo::maxPosts,
            ByteBufCodecs.BOOL, CampInfo::selected,
            CampInfo::new);

    /** A camp with more posts than the wire cap (only possible through hand-edited data) is sent with the first ones. */
    public CampInfo {
        camp = camp.map(c -> c.posts().size() > MAX_POSTS ? c.withPosts(c.posts().subList(0, MAX_POSTS)) : c)
                .map(c -> c.routes().size() > CampRules.MAX_ROUTES ? c.withRoutes(c.routes().subList(0, CampRules.MAX_ROUTES)) : c)
                // A saved route with more points than the wire allows (hand-edited data) is cut, never allowed to break the encode.
                .map(c -> c.withRoutes(c.routes().stream().map(r -> r.points().size() > Limits.PATROL_POINTS
                        ? r.withPoints(r.points().subList(0, Limits.PATROL_POINTS), r.join()) : r).toList()));
        selected = selected && camp.isPresent();
    }

    /** The camp is the scroll's selection (and exists). */
    public boolean drawsCamp() {
        return selected && camp.isPresent();
    }
}
