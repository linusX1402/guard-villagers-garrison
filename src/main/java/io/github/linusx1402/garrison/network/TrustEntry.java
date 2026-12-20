package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** One player on the viewer's own trust list; {@code name} is empty when no name is known. */
public record TrustEntry(UUID player, String name) {
    public static final StreamCodec<ByteBuf, TrustEntry> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, TrustEntry::player,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), TrustEntry::name,
            TrustEntry::new);
}
