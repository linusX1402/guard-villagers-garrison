package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardKind;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The state flags of a listed guard, grouped so later states (follow state) extend this record instead of the flat
 * {@link GuardEntry}. {@code stuck}: the guard failed {@code stuckAfterFailures} times to reach its duty and holds
 * where it gave up. {@code kind}: village, settlement-owned, personal or stray, derived on the server.
 */
public record GuardStatus(boolean stuck, GuardKind kind) {
    /** Not stuck, a stray. */
    public static final GuardStatus NONE = new GuardStatus(false, GuardKind.STRAY);

    /** The kind defaults to {@link GuardKind#STRAY}, the kind of a guard with no owner and no settlement. */
    public GuardStatus(boolean stuck) {
        this(stuck, GuardKind.STRAY);
    }

    public static final StreamCodec<ByteBuf, GuardStatus> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, GuardStatus::stuck,
            GuardKind.STREAM_CODEC, GuardStatus::kind,
            GuardStatus::new);
}
