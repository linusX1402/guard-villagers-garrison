package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * How a guard follows, seen from one viewer. {@code NONE}: it follows nobody. {@code FOLLOWING_YOU}: it follows the
 * viewer. {@code HOLDING_FOR_YOU}: the viewer is its leader but is not in its level, so it waits. {@code FOLLOWING_OTHER}:
 * it follows someone else. Only decides whether the card says Follow or Unfollow; the server checks every order again.
 */
public enum FollowState {
    NONE, FOLLOWING_YOU, HOLDING_FOR_YOU, FOLLOWING_OTHER;

    public static final StreamCodec<ByteBuf, FollowState> STREAM_CODEC = ByteBufCodecs.enumCodec(FollowState.class, FollowState::ordinal);

    /** True when the card offers Unfollow. */
    public boolean unfollowOffered() {
        return this == FOLLOWING_YOU || this == HOLDING_FOR_YOU;
    }
}
