package io.github.linusx1402.garrison.land;

import io.github.linusx1402.garrison.rules.SettlementLevels;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelTable;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.world.level.ChunkPos;

/** Pure: merges a village's footprint claim into its current (provisional) land. No world access. */
public final class FootprintApplication {
    private FootprintApplication() {}

    /**
     * The land after the footprint {@code claim} is applied: the current chunks, plus the claim without the chunks that
     * {@code taken} refuses (owned by or next to another settlement), reduced to the part joined to {@code centre}. The
     * level is the larger of the current one and the lowest that fits the chunk count and {@code members}
     * ({@code 0} for a newly generated village), so it is never lowered; over Castle it stays Castle and keeps every chunk.
     * Pending is cleared. A land that is not pending is returned unchanged (a second load changes nothing).
     */
    public static SettlementLand apply(SettlementLand current, ChunkPos centre, Set<ChunkPos> claim, int members,
            Predicate<ChunkPos> taken, LevelTable table) {
        if (!current.footprintPending()) return current;
        Set<ChunkPos> merged = new HashSet<>(current.chunks());
        for (ChunkPos c : claim) {
            if (!current.contains(c) && !taken.test(c)) merged.add(c);
        }
        Set<ChunkPos> kept = LandGeometry.keepCentrePart(merged, centre);
        var fitted = SettlementLevels.fitting(kept.size(), members, table);
        var level = fitted.compareTo(current.level()) > 0 ? fitted : current.level();
        return new SettlementLand(current.settlementId(), level, kept, false);
    }
}
