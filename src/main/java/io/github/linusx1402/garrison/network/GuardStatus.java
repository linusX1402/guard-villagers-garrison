package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The state flags of a listed guard, grouped so later states (loaded, last position, owner, follow state) extend this
 * record instead of the flat {@link GuardEntry}. {@code stuck}: the guard failed {@code stuckAfterFailures} times to
 * reach its duty and holds where it gave up.
 */
public record GuardStatus(boolean stuck) {
    public static final GuardStatus NONE = new GuardStatus(false);

    public static final StreamCodec<ByteBuf, GuardStatus> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, GuardStatus::stuck,
            GuardStatus::new);
}
