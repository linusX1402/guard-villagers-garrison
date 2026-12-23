package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;

/** What a player asks for at a Garrison Board. Nothing here names a settlement or a player: the server derives both. */
public sealed interface BoardAction {
    record ConfirmRank() implements BoardAction {}

    record CreateTerritory(String name) implements BoardAction {}

    record RenameTerritory(UUID territory, String name) implements BoardAction {}

    record DeleteTerritory(UUID territory) implements BoardAction {}

    /** Writes the territory to the orders scroll in the sender's inventory. */
    record SelectTerritory(UUID territory) implements BoardAction {}

    /** By name: online players and players already known to the mod only. */
    record AddTrust(String name) implements BoardAction {}

    record RemoveTrust(UUID player) implements BoardAction {}

    /** Asks for a fresh snapshot. */
    record Refresh() implements BoardAction {}

    StreamCodec<ByteBuf, BoardAction> STREAM_CODEC = ActionCodecs.byTag(
            a -> switch (a) {
                case ConfirmRank x -> 0;
                case CreateTerritory x -> 1;
                case RenameTerritory x -> 2;
                case DeleteTerritory x -> 3;
                case SelectTerritory x -> 4;
                case AddTrust x -> 5;
                case RemoveTrust x -> 6;
                case Refresh x -> 7;
            },
            StreamCodec.<ByteBuf, ConfirmRank>unit(new ConfirmRank()),
            StreamCodec.composite(ActionCodecs.NAME, CreateTerritory::name, CreateTerritory::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RenameTerritory::territory, ActionCodecs.NAME, RenameTerritory::name, RenameTerritory::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, DeleteTerritory::territory, DeleteTerritory::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, SelectTerritory::territory, SelectTerritory::new),
            StreamCodec.composite(ActionCodecs.NAME, AddTrust::name, AddTrust::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemoveTrust::player, RemoveTrust::new),
            StreamCodec.<ByteBuf, Refresh>unit(new Refresh()));
}
