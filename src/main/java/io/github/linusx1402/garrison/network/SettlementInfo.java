package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.NameSource;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

/**
 * What the board screen shows about the settlement itself.
 *
 * @param name the shown name (at most {@link ActionCodecs#NAME} long)
 * @param nameSource where the name comes from, so the screen can say where it comes from
 */
public record SettlementInfo(String name, NameSource nameSource) {
    public static final SettlementInfo DEFAULT = new SettlementInfo("", NameSource.GENERATED);

    public static final StreamCodec<ByteBuf, SettlementInfo> STREAM_CODEC = StreamCodec.composite(
            ActionCodecs.NAME, SettlementInfo::name,
            NameSource.STREAM_CODEC, SettlementInfo::nameSource,
            SettlementInfo::new);
}
