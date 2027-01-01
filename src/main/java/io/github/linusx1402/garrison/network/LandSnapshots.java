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
import java.util.Collection;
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

    /** Other settlements' chunks in the same dimension, however far (claims only exist where chunks were generated), nearest settlements first, at most {@link Limits#LAND_NEIGHBOUR_CHUNKS} chunks and {@link Limits#LAND_NEIGHBOURS} settlements. */
    static List<NeighbourLand> neighbours(GarrisonData data, Settlement settlement, SettlementLand land) {
        ChunkPos centre = LandGeometry.of(settlement.center());
        Map<UUID, Collection<ChunkPos>> all = new LinkedHashMap<>();
        for (Settlement other : data.settlements()) {
            if (other.id().equals(settlement.id()) || !other.dimension().equals(settlement.dimension())) continue;
            all.put(other.id(), data.land(other.id()).map(SettlementLand::chunks).orElse(Set.of()));
        }
        List<NeighbourLand> out = new ArrayList<>();
        select(centre, all, Limits.LAND_NEIGHBOUR_CHUNKS, Limits.LAND_NEIGHBOURS, Limits.LAND_CHUNKS_MAX)
                .forEach((id, chunks) -> out.add(new NeighbourLand(cut(data.name(id)), chunks)));
        return out;
    }

    /**
     * Picks whole settlements nearest first (by their nearest chunk to {@code centre}) until {@code maxChunks} chunks or
     * {@code maxSettlements} settlements are reached. A settlement that no longer fits is cut to its nearest chunks, so a
     * nearer one is never dropped for a farther one. One pass over the chunks; only the settlements that are sent are sorted.
     */
    static Map<UUID, List<Long>> select(ChunkPos centre, Map<UUID, ? extends Collection<ChunkPos>> all,
            int maxChunks, int maxSettlements, int perSettlement) {
        record Ranked(UUID id, Collection<ChunkPos> chunks, long distance) {}
        List<Ranked> ranked = new ArrayList<>(all.size());
        for (var e : all.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            long best = Long.MAX_VALUE;
            for (ChunkPos c : e.getValue()) best = Math.min(best, distance(centre, c));
            ranked.add(new Ranked(e.getKey(), e.getValue(), best));
        }
        ranked.sort(Comparator.comparingLong(Ranked::distance).thenComparing(Ranked::id));
        Map<UUID, List<Long>> out = new LinkedHashMap<>();
        int left = maxChunks;
        for (Ranked r : ranked) {
            if (left <= 0 || out.size() >= maxSettlements) break;
            int take = Math.min(Math.min(r.chunks().size(), perSettlement), left);
            List<ChunkPos> list = new ArrayList<>(r.chunks());
            if (take < list.size()) {
                list.sort(Comparator.comparingLong((ChunkPos c) -> distance(centre, c)).thenComparingLong(c -> c.pack()));
            }
            List<Long> packed = new ArrayList<>(take);
            for (int i = 0; i < take; i++) packed.add(list.get(i).pack());
            out.put(r.id(), packed);
            left -= take;
        }
        return out;
    }

    private static long distance(ChunkPos centre, ChunkPos c) {
        long dx = c.x() - centre.x();
        long dz = c.z() - centre.z();
        return dx * dx + dz * dz;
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
