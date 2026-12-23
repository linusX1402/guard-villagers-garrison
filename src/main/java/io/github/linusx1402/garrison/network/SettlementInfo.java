package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.NameSource;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What the board screen shows about the settlement itself.
 *
 * @param shapeReach horizontal blocks from the centre that areas, posts and patrol points may reach
 * @param name the shown name (at most {@link ActionCodecs#NAME} long)
 * @param nameSource where the name comes from, so the screen can say "named after the waystone"
 */
public record SettlementInfo(int shapeReach, String name, NameSource nameSource) {
    public static final SettlementInfo DEFAULT = new SettlementInfo(0, "", NameSource.GENERATED);

    public SettlementInfo(int shapeReach) {
        this(shapeReach, "", NameSource.GENERATED);
    }

    public static final StreamCodec<ByteBuf, SettlementInfo> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SettlementInfo::shapeReach,
            ActionCodecs.NAME, SettlementInfo::name,
            NameSource.STREAM_CODEC, SettlementInfo::nameSource,
            SettlementInfo::new);
}
