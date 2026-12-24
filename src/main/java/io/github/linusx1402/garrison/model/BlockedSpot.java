package io.github.linusx1402.garrison.model;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A post or patrol point a guard could not reach and that no longer has room to stand (Phase 1.3).
 * {@code shape} is the post id or the route id; {@code point} is the point index in the route, {@link #POST} for a
 * post. {@code pos} is where the spot was when it was checked, so an edited spot does not stay marked.
 * {@code reason} is the {@link io.github.linusx1402.garrison.rules.Footing} key ("no_floor" or "no_headroom").
 */
public record BlockedSpot(UUID shape, int point, BlockPos pos, String reason) {
    public static final int POST = -1;
    private static final int REASON_LENGTH = 32;

    public static final StreamCodec<ByteBuf, BlockedSpot> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, BlockedSpot::shape,
            ByteBufCodecs.VAR_INT, BlockedSpot::point,
            BlockPos.STREAM_CODEC, BlockedSpot::pos,
            ByteBufCodecs.stringUtf8(REASON_LENGTH), BlockedSpot::reason,
            BlockedSpot::new);

    public boolean same(UUID shape, int point) {
        return this.shape.equals(shape) && this.point == point;
    }

    /** True while the territory still has this post or route point at the same position. */
    public boolean stillIn(Territory territory) {
        if (point == POST) return territory.posts().stream().anyMatch(p -> p.id().equals(shape) && p.pos().equals(pos));
        return territory.route(shape).filter(r -> point < r.points().size() && r.points().get(point).equals(pos)).isPresent();
    }
}
