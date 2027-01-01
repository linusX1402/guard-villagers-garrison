package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.UUID;
import io.github.linusx1402.garrison.model.Limits;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What a player asks for at a Scribe's Desk. Nothing here names a settlement or a player: the server derives both. */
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

    /** Renames the board's own settlement; a blank name goes back to the generated one. */
    record RenameSettlement(String name) implements BoardAction {}

    /** Dissolves the board's own settlement; the id must be that settlement's, a stale or foreign one is refused. Needs the rank. */
    record DissolveSettlement(UUID settlement) implements BoardAction {}

    /** Moves the sender's own personal guard (entity id in the board's level) into the board's settlement. */
    record MoveIn(int entityId) implements BoardAction {}

    /** Moves the sender's own member of the board's settlement out; it becomes their personal guard. */
    record MoveOut(int entityId) implements BoardAction {}

    /** Unassigns a member of the board's settlement that is not loaded, by guard UUID (the roster names it). */
    record UnassignOffline(UUID guard) implements BoardAction {}

    /** Claims the board's unowned settlement for the sender (rank, limit and price are checked on the server). */
    record Claim() implements BoardAction {}

    /** Owner only: leaves the settlement; it keeps everything else and, with a whitelist, stays with those players. */
    record Abandon() implements BoardAction {}

    /** Owner only: hands the settlement to a whitelisted player. */
    record Transfer(UUID player) implements BoardAction {}

    /** Owner only: puts a player (online, or known to this world) on the whitelist or, with {@code blacklist}, the blacklist. */
    record ListAdd(String name, boolean blacklist) implements BoardAction {}

    /** Owner only: takes a player off the whitelist or the blacklist. */
    record ListRemove(UUID player, boolean blacklist) implements BoardAction {}

    /** Claims and releases chunks of the board's settlement in one batch (chunk positions packed with {@code ChunkPos.pack}); all or nothing. */
    record ApplyLand(List<Long> claim, List<Long> release) implements BoardAction {
        public ApplyLand {
            claim = List.copyOf(claim);
            release = List.copyOf(release);
        }
    }

    /** Buys the next level of the board's settlement. */
    record UpgradeLevel() implements BoardAction {}

    /** Asks for a fresh snapshot. */
    record Refresh() implements BoardAction {}

    /** Packed chunk positions, at most one batch. */
    StreamCodec<ByteBuf, List<Long>> CHUNKS = ByteBufCodecs.VAR_LONG.apply(ByteBufCodecs.list(Limits.LAND_BATCH));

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
                case RenameSettlement x -> 8;
                case DissolveSettlement x -> 9;
                case MoveIn x -> 10;
                case MoveOut x -> 11;
                case UnassignOffline x -> 12;
                case Claim x -> 13;
                case Transfer x -> 14;
                case ListAdd x -> 15;
                case ListRemove x -> 16;
                case ApplyLand x -> 17;
                case UpgradeLevel x -> 18;
                case Abandon x -> 19;
            },
            StreamCodec.<ByteBuf, ConfirmRank>unit(new ConfirmRank()),
            StreamCodec.composite(ActionCodecs.NAME, CreateTerritory::name, CreateTerritory::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RenameTerritory::territory, ActionCodecs.NAME, RenameTerritory::name, RenameTerritory::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, DeleteTerritory::territory, DeleteTerritory::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, SelectTerritory::territory, SelectTerritory::new),
            StreamCodec.composite(ActionCodecs.NAME, AddTrust::name, AddTrust::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemoveTrust::player, RemoveTrust::new),
            StreamCodec.<ByteBuf, Refresh>unit(new Refresh()),
            StreamCodec.composite(ActionCodecs.NAME, RenameSettlement::name, RenameSettlement::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, DissolveSettlement::settlement, DissolveSettlement::new),
            StreamCodec.composite(ByteBufCodecs.VAR_INT, MoveIn::entityId, MoveIn::new),
            StreamCodec.composite(ByteBufCodecs.VAR_INT, MoveOut::entityId, MoveOut::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, UnassignOffline::guard, UnassignOffline::new),
            StreamCodec.<ByteBuf, Claim>unit(new Claim()),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, Transfer::player, Transfer::new),
            StreamCodec.composite(ActionCodecs.NAME, ListAdd::name, ByteBufCodecs.BOOL, ListAdd::blacklist, ListAdd::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, ListRemove::player, ByteBufCodecs.BOOL, ListRemove::blacklist, ListRemove::new),
            StreamCodec.composite(CHUNKS, ApplyLand::claim, CHUNKS, ApplyLand::release, ApplyLand::new),
            StreamCodec.<ByteBuf, UpgradeLevel>unit(new UpgradeLevel()),
            StreamCodec.<ByteBuf, Abandon>unit(new Abandon()));
}
