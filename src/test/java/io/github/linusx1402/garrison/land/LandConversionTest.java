package io.github.linusx1402.garrison.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.SettlementLevels;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelSpec;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelTable;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class LandConversionTest {
    private static final LevelTable TABLE = new LevelTable(
            new LevelSpec(16, 8, 0), new LevelSpec(36, 16, 150), new LevelSpec(64, 32, 200),
            new LevelSpec(100, 48, 250), new LevelSpec(144, 64, 300));

    private static LandConversion.Input in(UUID id, int cx, int cz, Set<ChunkPos> shapes, int members, boolean village) {
        return new LandConversion.Input(id, new ChunkPos(cx, cz), shapes, members, village);
    }

    private static LandConversion.Result one(LandConversion.Input in) {
        return LandConversion.plan(List.of(in), TABLE).get(in.id());
    }

    @Test
    void centreOnlyIsA3x3Outpost() {
        UUID a = UUID.randomUUID();
        var r = one(in(a, 0, 0, Set.of(), 0, false));
        assertEquals(LandGeometry.square(new ChunkPos(0, 0), 1), r.chunks());
        assertEquals(SettlementLevel.OUTPOST, r.level());
        assertFalse(r.pending());
    }

    @Test
    void farAreaIsBridged() {
        UUID a = UUID.randomUUID();
        var r = one(in(a, 0, 0, Set.of(new ChunkPos(9, 0)), 0, false));
        assertTrue(r.chunks().contains(new ChunkPos(9, 0)));
        assertTrue(LandGeometry.connected(r.chunks()));
        assertTrue(r.chunks().contains(new ChunkPos(0, 0)));
        assertEquals(17, r.chunks().size()); // 3x3, path x=2..8, the shape
        assertEquals(SettlementLevel.HAMLET, r.level());
    }

    @Test
    void bridgeGoesAroundOtherLand() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        // b sits in the straight line between a and a's shape
        var plan = LandConversion.plan(List.of(
                in(a, 0, 0, Set.of(new ChunkPos(8, 0)), 0, false),
                in(b, 4, 0, Set.of(), 0, false)), TABLE);
        Set<ChunkPos> claimA = plan.get(a).chunks();
        assertTrue(claimA.contains(new ChunkPos(8, 0)));
        assertTrue(LandGeometry.connected(claimA));
        for (ChunkPos c : plan.get(b).chunks()) assertFalse(claimA.contains(c));
    }

    @Test
    void noPathLeavesShapeOutside() {
        UUID a = UUID.randomUUID();
        // a ring of free chunks is not available: block everything around the shape with a pre-owned wall
        var plan = LandConversion.plan(List.of(in(a, 0, 0, Set.of(new ChunkPos(6, 0)), 0, false)), TABLE,
                c -> c.x() == 4 && c.z() >= -40 && c.z() <= 40);
        assertFalse(plan.get(a).chunks().contains(new ChunkPos(6, 0)));
        assertEquals(LandGeometry.square(new ChunkPos(0, 0), 1), plan.get(a).chunks());
    }

    @Test
    void laterShapesNeverTakeAnEarlierCentre() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        // a's shape covers b's centre area; b is registered second but its 3x3 is claimed in pass 1
        var plan = LandConversion.plan(List.of(
                in(a, 0, 0, LandGeometry.square(new ChunkPos(5, 0), 2), 0, false),
                in(b, 5, 0, Set.of(), 0, false)), TABLE);
        assertEquals(LandGeometry.square(new ChunkPos(5, 0), 1), plan.get(b).chunks());
        for (ChunkPos c : plan.get(b).chunks()) assertFalse(plan.get(a).chunks().contains(c));
        assertTrue(plan.get(a).chunks().contains(new ChunkPos(3, 0)));
    }

    @Test
    void firstRegisteredWinsContestedCentres() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        var plan = LandConversion.plan(List.of(in(a, 0, 0, Set.of(), 0, false), in(b, 1, 0, Set.of(), 0, false)), TABLE);
        assertEquals(9, plan.get(a).chunks().size());
        for (ChunkPos c : plan.get(b).chunks()) assertFalse(plan.get(a).chunks().contains(c));
    }

    @Test
    void membersRaiseTheLevel() {
        UUID a = UUID.randomUUID();
        var r = one(in(a, 0, 0, Set.of(), 30, false));
        assertEquals(9, r.chunks().size());
        assertEquals(SettlementLevels.fitting(9, 30, TABLE), r.level());
        assertTrue(r.level().ordinal() >= SettlementLevel.VILLAGE.ordinal());
    }

    @Test
    void tooMuchIsCastleOverTheLimit() {
        UUID a = UUID.randomUUID();
        var r = one(in(a, 0, 0, LandGeometry.square(new ChunkPos(0, 0), 7), 0, false)); // 15x15 = 225
        assertEquals(225, r.chunks().size());
        assertEquals(SettlementLevel.CASTLE, r.level());
    }

    @Test
    void villagesStayPending() {
        UUID a = UUID.randomUUID();
        assertTrue(one(in(a, 0, 0, Set.of(), 0, true)).pending());
    }

    @Test
    void landlessWhenTheCentreIsTaken() {
        UUID a = UUID.randomUUID();
        var plan = LandConversion.plan(List.of(in(a, 0, 0, Set.of(), 0, false)), TABLE, c -> c.x() == 0 && c.z() == 0);
        assertTrue(plan.get(a).chunks().isEmpty());
    }
}
