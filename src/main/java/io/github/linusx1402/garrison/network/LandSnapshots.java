package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.command.LandBlockers;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.rules.SettlementLevels;
import io.github.linusx1402.garrison.rules.UpgradeCost;
import io.github.linusx1402.garrison.rules.UpgradeCosts;
import io.github.linusx1402.garrison.rules.UpgradeInventory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/** Builds the {@link LandInfo} of a board snapshot. Every list is cut to its codec bound here, so encoding never throws. */
public final class LandSnapshots {
    /** Neighbours are looked for this many chunks around the own land's bounding box. */
    static final int NEIGHBOUR_MARGIN = 12;

    private LandSnapshots() {}

    public static LandInfo of(ServerPlayer player, GarrisonData data, Settlement settlement, BlockPos boardPos) {
        long desk = LandGeometry.of(boardPos).pack();
        Optional<SettlementLand> found = data.land(settlement.id());
        if (found.isEmpty()) {
            SettlementLevels.LevelSpec spec = SettlementLevels.spec(SettlementLevel.OUTPOST);
            return new LandInfo(SettlementLevel.OUTPOST, spec.maxChunks(), spec.maxGuards(), desk, List.of(), false, List.of(), Optional.empty(), List.of());
        }
        SettlementLand land = found.get();
        SettlementLevels.LevelSpec spec = SettlementLevels.spec(land.level());
        Set<ChunkPos> blocked = new HashSet<>(LandBlockers.blocked((net.minecraft.server.level.ServerLevel) player.level(), data, settlement, boardPos, land.chunks()));
        blocked.retainAll(land.chunks());
        return new LandInfo(land.level(), spec.maxChunks(), spec.maxGuards(), desk,
                OrdersFrame.bounded(settlement.center(), land.chunks()), land.footprintPending(),
                neighbours(data, settlement, land), upgrade(player, data, land),
                OrdersFrame.bounded(settlement.center(), blocked));
    }

    /** Other settlements' chunks in the same dimension near the land, nearest to the centre first, at most {@link Limits#LAND_NEIGHBOUR_CHUNKS} chunks and {@link Limits#LAND_NEIGHBOURS} settlements. */
    static List<NeighbourLand> neighbours(GarrisonData data, Settlement settlement, SettlementLand land) {
        ChunkPos centre = LandGeometry.of(settlement.center());
        int minX = centre.x(), maxX = centre.x(), minZ = centre.z(), maxZ = centre.z();
        for (ChunkPos c : land.chunks()) {
            minX = Math.min(minX, c.x());
            maxX = Math.max(maxX, c.x());
            minZ = Math.min(minZ, c.z());
            maxZ = Math.max(maxZ, c.z());
        }
        record Near(UUID owner, ChunkPos chunk, long distance) {}
        List<Near> near = new ArrayList<>();
        for (Settlement other : data.settlements()) {
            if (other.id().equals(settlement.id()) || !other.dimension().equals(settlement.dimension())) continue;
            for (ChunkPos c : data.land(other.id()).map(SettlementLand::chunks).orElse(Set.of())) {
                if (c.x() < minX - NEIGHBOUR_MARGIN || c.x() > maxX + NEIGHBOUR_MARGIN
                        || c.z() < minZ - NEIGHBOUR_MARGIN || c.z() > maxZ + NEIGHBOUR_MARGIN) continue;
                long dx = c.x() - centre.x();
                long dz = c.z() - centre.z();
                near.add(new Near(other.id(), c, dx * dx + dz * dz));
            }
        }
        near.sort(Comparator.comparingLong(Near::distance).thenComparingLong(n -> n.chunk().pack()));
        Map<UUID, List<Long>> grouped = new LinkedHashMap<>();
        for (Near n : near.subList(0, Math.min(near.size(), Limits.LAND_NEIGHBOUR_CHUNKS))) {
            List<Long> list = grouped.get(n.owner());
            if (list == null) {
                if (grouped.size() >= Limits.LAND_NEIGHBOURS) continue;
                list = new ArrayList<>();
                grouped.put(n.owner(), list);
            }
            list.add(n.chunk().pack());
        }
        List<NeighbourLand> out = new ArrayList<>();
        grouped.forEach((id, chunks) -> out.add(new NeighbourLand(cut(data.name(id)), chunks)));
        return out;
    }

    static Optional<UpgradeInfo> upgrade(ServerPlayer player, GarrisonData data, SettlementLand land) {
        Optional<SettlementLevel> next = land.level().next();
        if (next.isEmpty()) return Optional.empty();
        Optional<UpgradeCost> cost = UpgradeCosts.costFor(next.get());
        if (cost.isEmpty()) return Optional.empty();
        SettlementLevels.LevelSpec spec = SettlementLevels.spec(next.get());
        Map<UpgradeCost.CostEntry, Integer> have = UpgradeInventory.countAll(player, cost.get());
        List<CostLine> lines = new ArrayList<>();
        for (UpgradeCost.CostEntry e : cost.get().entries()) {
            lines.add(new CostLine(e.id(), e.tag(), e.count(), have.getOrDefault(e, 0)));
        }
        return Optional.of(new UpgradeInfo(next.get(), spec.maxChunks(), spec.maxGuards(), spec.reputation(),
                data.standing(player.getUUID()).reputation(), lines.subList(0, Math.min(lines.size(), UpgradeCost.MAX_ENTRIES)),
                player.isCreative()));
    }

    private static String cut(String text) {
        return text.length() <= NetLimits.TEXT ? text : text.substring(0, NetLimits.TEXT);
    }
}
