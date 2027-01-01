package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One settlement on the Personal Guards screen: how many of the viewer's guards serve there. Counted from all the viewer's
 * settlement guards, so the numbers stay right when the row list is cut at {@link NetLimits#OWNED_ROWS}.
 *
 * @param id      the settlement's id (two settlements may share a name)
 * @param name    its shown name (cut to {@link NetLimits#TEXT})
 * @param count   the viewer's guards there
 * @param loaded  how many of them are loaded
 * @param nearest horizontal blocks to the nearest of them when it is in the viewer's dimension, else -1
 */
public record SettlementTally(UUID id, String name, int count, int loaded, int nearest) {
    public SettlementTally {
        if (name == null) name = "";
        if (name.length() > NetLimits.TEXT) name = name.substring(0, NetLimits.TEXT);
    }

    public static final StreamCodec<ByteBuf, SettlementTally> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, SettlementTally::id,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), SettlementTally::name,
            ByteBufCodecs.VAR_INT, SettlementTally::count,
            ByteBufCodecs.VAR_INT, SettlementTally::loaded,
            ByteBufCodecs.VAR_INT, v -> v.nearest + 1,
            (id, name, count, loaded, nearest) -> new SettlementTally(id, name, count, loaded, nearest - 1));
}
