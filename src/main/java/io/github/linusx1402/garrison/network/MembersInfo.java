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
 * @param members the roster's member count of the settlement, shown against {@code cap}
 * @param cap the settlement's member cap ({@code SettlementCaps.capFor}); members over it are shown in red
 * @param personal the viewer's personal guards and the personal cap (the Garrison card, M3b-S4)
 */
public record MembersInfo(List<RosterRow> unloaded, int members, int cap, Personal personal) {
    public static final MembersInfo NONE = new MembersInfo(List.of(), 0);

    /** The viewer's personal guard count against {@code personalGuardCap}. */
    public record Personal(int count, int cap) {
        public static final Personal NONE = new Personal(0, 0);

        public static final StreamCodec<ByteBuf, Personal> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Personal::count,
                ByteBufCodecs.VAR_INT, Personal::cap,
                Personal::new);
    }

    public MembersInfo {
        unloaded = List.copyOf(unloaded);
    }

    /** No cap and no personal counts (old callers and tests). */
    public MembersInfo(List<RosterRow> unloaded, int members) {
        this(unloaded, members, 0, Personal.NONE);
    }

    public static final StreamCodec<ByteBuf, MembersInfo> STREAM_CODEC = StreamCodec.composite(
            RosterRow.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.LISTED_GUARDS)), MembersInfo::unloaded,
            ByteBufCodecs.VAR_INT, MembersInfo::members,
            ByteBufCodecs.VAR_INT, MembersInfo::cap,
            Personal.STREAM_CODEC, MembersInfo::personal,
            MembersInfo::new);
}
