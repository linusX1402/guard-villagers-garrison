package io.github.linusx1402.garrison.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.land.LandConversion;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelSpec;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelTable;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class LandConverterReachTest {
    private static final ResourceKey<Level> OW = Level.OVERWORLD;
    private static final LevelTable TABLE = new LevelTable(
            new LevelSpec(16, 8, 0), new LevelSpec(36, 16, 150), new LevelSpec(64, 32, 200),
            new LevelSpec(100, 48, 250), new LevelSpec(144, 64, 300));

    private static Set<ChunkPos> shapesWithHome(SettlementKind kind, BlockPos centre, BlockPos home) {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(kind, OW, centre);
        GlobalPos h = GlobalPos.of(OW, home);
        data.putRoster(new RosterEntry(UUID.randomUUID(), "G", Optional.empty(), Optional.of(s.id()), GuardRole.STAY,
                Optional.empty(), h, 0, 0, false, false, Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(h)));
        return LandConverter.shapeChunks(data, s);
    }

    @Test
    void farHomeLeavesDeskSettlementAtOutpost() {
        BlockPos centre = new BlockPos(0, 64, 0);
        Set<ChunkPos> shapes = shapesWithHome(SettlementKind.BOARD, centre, new BlockPos(5000, 64, 0));
        assertTrue(shapes.isEmpty());
        UUID id = UUID.randomUUID();
        var r = LandConversion.plan(List.of(new LandConversion.Input(id, LandGeometry.of(centre), shapes, 1, false)),
                TABLE).get(id);
        assertEquals(LandGeometry.square(LandGeometry.of(centre), 1), r.chunks());
        assertEquals(SettlementLevel.OUTPOST, r.level());
    }

    @Test
    void homeInsideReachIsIncluded() {
        Set<ChunkPos> board = shapesWithHome(SettlementKind.BOARD, new BlockPos(0, 64, 0), new BlockPos(150, 64, 0));
        assertTrue(board.contains(new ChunkPos(150 >> 4, 0)));
        Set<ChunkPos> village = shapesWithHome(SettlementKind.VILLAGE, new BlockPos(0, 64, 0), new BlockPos(150, 64, 0));
        assertTrue(village.contains(new ChunkPos(150 >> 4, 0)));
        Set<ChunkPos> villageFar = shapesWithHome(SettlementKind.VILLAGE, new BlockPos(0, 64, 0), new BlockPos(170, 64, 0));
        assertFalse(villageFar.contains(new ChunkPos(170 >> 4, 0)));
    }

    @Test
    void farShapeDoesNotBlowUpTheBridge() {
        ChunkPos far = new ChunkPos(3_000_000, 3_000_000);
        Set<ChunkPos> set = new java.util.HashSet<>(LandGeometry.square(new ChunkPos(0, 0), 1));
        set.add(far);
        Set<ChunkPos> out = LandGeometry.bridge(set, new ChunkPos(0, 0), c -> false);
        assertFalse(out.contains(far));
        assertEquals(LandGeometry.square(new ChunkPos(0, 0), 1), out);
    }
}
