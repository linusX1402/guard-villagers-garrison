package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A stuck guard on the territory map: the post, route or area it cannot reach and the guard's name. */
public record StuckMark(UUID shape, String guardName) {
    public static final StreamCodec<ByteBuf, StuckMark> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, StuckMark::shape,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), StuckMark::guardName,
            StuckMark::new);
}
