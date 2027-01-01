package io.github.linusx1402.garrison.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.SettlementLevels.LevelSpec;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelTable;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class FootprintApplicationTest {
    private static final LevelTable TABLE = new LevelTable(new LevelSpec(4, 2, 0), new LevelSpec(9, 4, 1),
            new LevelSpec(16, 8, 2), new LevelSpec(25, 12, 3), new LevelSpec(36, 16, 4));
    private static final ChunkPos CENTRE = new ChunkPos(0, 0);
    private static final UUID ID = UUID.randomUUID();

    private static Set<ChunkPos> rect(int x0, int z0, int x1, int z1) {
        Set<ChunkPos> s = new HashSet<>();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) s.add(new ChunkPos(x, z));
        return s;
    }

    private static SettlementLand provisional(SettlementLevel level) {
        return new SettlementLand(ID, level, rect(-1, -1, 1, 1), true);
    }

    @Test
    void unionOfCurrentLandAndClaimClearsPending() {
        SettlementLand out = FootprintApplication.apply(provisional(SettlementLevel.OUTPOST), CENTRE, rect(-2, -2, 2, 2), 0, c -> false, TABLE);
        assertEquals(rect(-2, -2, 2, 2), out.chunks());
        assertFalse(out.footprintPending());
    }

    @Test
    void currentChunksStayEvenIfTheClaimLacksThem() {
        SettlementLand out = FootprintApplication.apply(provisional(SettlementLevel.OUTPOST), CENTRE, rect(1, -1, 3, 1), 0, c -> false, TABLE);
        assertTrue(out.chunks().containsAll(rect(-1, -1, 3, 1)));
    }

    @Test
    void chunksTakenByOthersAreSkipped() {
        SettlementLand out = FootprintApplication.apply(provisional(SettlementLevel.OUTPOST), CENTRE, rect(-3, -3, 3, 3), 0,
                c -> c.x() >= 3, TABLE);
        assertEquals(rect(-3, -3, 2, 3), out.chunks());
    }

    @Test
    void partCutOffFromTheCentreIsDropped() {
        // a wall at x == 2 splits off x >= 3
        SettlementLand out = FootprintApplication.apply(provisional(SettlementLevel.OUTPOST), CENTRE, rect(-1, -1, 4, 1), 0,
                c -> c.x() == 2, TABLE);
        assertEquals(rect(-1, -1, 1, 1), out.chunks());
    }

    @Test
    void levelIsNeverLowered() {
        SettlementLand out = FootprintApplication.apply(provisional(SettlementLevel.TOWN), CENTRE, rect(-1, -1, 1, 1), 0, c -> false, TABLE);
        assertEquals(SettlementLevel.TOWN, out.level());
    }

    @Test
    void newVillageLevelFitsChunksOnly() {
        SettlementLand out = FootprintApplication.apply(provisional(SettlementLevel.OUTPOST), CENTRE, rect(-2, -2, 2, 2), 0, c -> false, TABLE);
        assertEquals(SettlementLevel.TOWN, out.level()); // 25 chunks
    }

    @Test
    void membersOfAConvertedVillageRaiseTheLevel() {
        SettlementLand out = FootprintApplication.apply(provisional(SettlementLevel.OUTPOST), CENTRE, rect(-1, -1, 1, 1), 10, c -> false, TABLE);
        assertEquals(SettlementLevel.TOWN, out.level()); // 9 chunks would be Hamlet, 10 guards need Town
    }

    @Test
    void overCastleKeepsEveryChunk() {
        Set<ChunkPos> claim = rect(-3, -3, 3, 3); // 49 > 36
        SettlementLand out = FootprintApplication.apply(provisional(SettlementLevel.OUTPOST), CENTRE, claim, 0, c -> false, TABLE);
        assertEquals(SettlementLevel.CASTLE, out.level());
        assertEquals(claim, out.chunks());
    }

    @Test
    void settledLandChangesNothing() {
        SettlementLand settled = provisional(SettlementLevel.HAMLET).withPending(false);
        assertSame(settled, FootprintApplication.apply(settled, CENTRE, rect(-5, -5, 5, 5), 0, c -> false, TABLE));
    }
}
