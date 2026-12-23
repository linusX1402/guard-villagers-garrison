package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The roster side of a board snapshot.
 *
 * @param unloaded members that are not loaded in the board's level, newest {@code lastSeen} first; loaded plus
 *                 unloaded rows together stay within {@link NetLimits#LISTED_GUARDS}
 * @param members the roster's member count of the settlement (M3b shows it against the cap)
 */
public record MembersInfo(List<RosterRow> unloaded, int members) {
    public static final MembersInfo NONE = new MembersInfo(List.of(), 0);

    public MembersInfo {
        unloaded = List.copyOf(unloaded);
    }

    public static final StreamCodec<ByteBuf, MembersInfo> STREAM_CODEC = StreamCodec.composite(
            RosterRow.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.LISTED_GUARDS)), MembersInfo::unloaded,
            ByteBufCodecs.VAR_INT, MembersInfo::members,
            MembersInfo::new);
}
