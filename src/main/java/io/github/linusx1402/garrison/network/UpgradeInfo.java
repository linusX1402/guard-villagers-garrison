package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.rules.UpgradeCost;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The next level and what it takes.
 *
 * @param reputationNeeded the viewer's global reputation the next level needs
 * @param reputationHave   the viewer's global reputation
 * @param costs            at most {@link UpgradeCost#MAX_ENTRIES} lines
 * @param creative         the viewer pays no cost
 */
public record UpgradeInfo(SettlementLevel next, int nextMaxChunks, int nextMaxGuards, double reputationNeeded, double reputationHave,
                          List<CostLine> costs, boolean creative) {
    public UpgradeInfo {
        costs = List.copyOf(costs);
    }

    public static final StreamCodec<ByteBuf, UpgradeInfo> STREAM_CODEC = StreamCodec.composite(
            SettlementLevel.STREAM_CODEC, UpgradeInfo::next,
            ByteBufCodecs.VAR_INT, UpgradeInfo::nextMaxChunks,
            ByteBufCodecs.VAR_INT, UpgradeInfo::nextMaxGuards,
            ByteBufCodecs.DOUBLE, UpgradeInfo::reputationNeeded,
            ByteBufCodecs.DOUBLE, UpgradeInfo::reputationHave,
            CostLine.STREAM_CODEC.apply(ByteBufCodecs.list(UpgradeCost.MAX_ENTRIES)), UpgradeInfo::costs,
            ByteBufCodecs.BOOL, UpgradeInfo::creative,
            UpgradeInfo::new);
}
