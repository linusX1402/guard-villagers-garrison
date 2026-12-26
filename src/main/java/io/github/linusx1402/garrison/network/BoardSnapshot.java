package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.LogEntry;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.reputation.RankProgress;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Everything a board screen draws. It holds the viewer's own rank progress and trust list only; nobody else's
 * reputation or trust list is ever included.
 *
 * @param activeTerritory the territory stored on an orders scroll in the viewer's inventory, if any
 * @param recent the viewer's own recent activity in this settlement, newest first, at most {@link Limits#ACTIVITY_LOG}
 * @param settlement facts about the settlement itself (shape reach)
 * @param guards loaded guards of the settlement plus the viewer's own nearby guards, at most {@link NetLimits#LISTED_GUARDS}
 * @param members the members that are not loaded (greyed, read-only rows) and the member count; {@link MembersInfo#NONE} when unknown
 */
public record BoardSnapshot(RankProgress rank, UUID settlementId, SettlementKind kind, BlockPos centre,
                            List<TerritoryEntry> territories, boolean hasOrders, Optional<UUID> activeTerritory,
                            List<GuardEntry> guards, List<TrustEntry> trusted, List<LogEntry> recent,
                            SettlementInfo settlement, MembersInfo members) {
    /** Without roster information: no unloaded rows, member count 0. */
    public BoardSnapshot(RankProgress rank, UUID settlementId, SettlementKind kind, BlockPos centre,
                         List<TerritoryEntry> territories, boolean hasOrders, Optional<UUID> activeTerritory,
                         List<GuardEntry> guards, List<TrustEntry> trusted, List<LogEntry> recent, SettlementInfo settlement) {
        this(rank, settlementId, kind, centre, territories, hasOrders, activeTerritory, guards, trusted, recent, settlement, MembersInfo.NONE);
    }

    static final StreamCodec<ByteBuf, RankProgress> RANK_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, RankProgress::reputation,
            ByteBufCodecs.DOUBLE, RankProgress::threshold,
            ByteBufCodecs.VAR_INT, RankProgress::kills,
            ByteBufCodecs.VAR_INT, RankProgress::requiredKills,
            ByteBufCodecs.BOOL, RankProgress::raidWon,
            ByteBufCodecs.BOOL, RankProgress::mayConfirm,
            ByteBufCodecs.BOOL, RankProgress::commander,
            ByteBufCodecs.DOUBLE, RankProgress::recruitReputation,
            ByteBufCodecs.DOUBLE, RankProgress::convertReputation,
            RankProgress::new);

    public static final StreamCodec<RegistryFriendlyByteBuf, BoardSnapshot> STREAM_CODEC = StreamCodec.composite(
            RANK_CODEC, BoardSnapshot::rank,
            UUIDUtil.STREAM_CODEC, BoardSnapshot::settlementId,
            SettlementKind.STREAM_CODEC, BoardSnapshot::kind,
            BlockPos.STREAM_CODEC, BoardSnapshot::centre,
            TerritoryEntry.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.TERRITORIES_PER_SETTLEMENT)), BoardSnapshot::territories,
            ByteBufCodecs.BOOL, BoardSnapshot::hasOrders,
            ActionCodecs.OPTIONAL_UUID, BoardSnapshot::activeTerritory,
            GuardEntry.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.LISTED_GUARDS)), BoardSnapshot::guards,
            TrustEntry.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.TRUSTED_PLAYERS)), BoardSnapshot::trusted,
            LogEntry.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.ACTIVITY_LOG)), BoardSnapshot::recent,
            SettlementInfo.STREAM_CODEC, BoardSnapshot::settlement,
            MembersInfo.STREAM_CODEC, BoardSnapshot::members,
            BoardSnapshot::new);
}
