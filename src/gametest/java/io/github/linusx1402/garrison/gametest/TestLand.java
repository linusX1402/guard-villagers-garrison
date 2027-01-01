package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.rules.SettlementLevels;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Land for GameTest settlements without the spacing rules: chunks are taken from any other owner. */
public final class TestLand {
    private TestLand() {}

    /** Replaces the land of {@code s} by the square of {@code chunkRadius} around its centre chunk (0 = one chunk). */
    public static SettlementLand give(GarrisonData d, Settlement s, int chunkRadius) {
        Set<ChunkPos> chunks = LandGeometry.square(LandGeometry.of(s.center()), chunkRadius);
        for (Settlement other : d.settlements()) {
            if (other.id().equals(s.id()) || !other.dimension().equals(s.dimension())) continue;
            d.land(other.id()).ifPresent(l -> {
                Set<ChunkPos> kept = new HashSet<>(l.chunks());
                if (kept.removeAll(chunks)) d.setLand(l.withChunks(kept));
            });
        }
        SettlementLand land = new SettlementLand(s.id(), SettlementLevels.fitting(chunks.size(), d.members(s.id()).size()),
                chunks, false);
        d.setLand(land);
        return land;
    }

    /** Registers a settlement and gives it land of {@code chunkRadius} (use 3-4 for wide areas). */
    public static Settlement settlement(ServerLevel level, SettlementKind kind, BlockPos centre, int chunkRadius) {
        GarrisonData d = GarrisonData.get(level.getServer());
        Settlement s = d.registerSettlement(kind, level.dimension(), centre);
        give(d, s, chunkRadius);
        return s;
    }
}
