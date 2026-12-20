package io.github.linusx1402.garrison.data;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.model.*;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class GarrisonDataTest {
    private static final int RADIUS = 96;

    @Test
    void settlementMergesWithinRadius() {
        GarrisonData data = new GarrisonData();
        Settlement first = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, new BlockPos(0, 64, 0), RADIUS);

        assertSame(first, data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(95, 70, 0), RADIUS));
        assertEquals(1, data.settlements().size());
        assertSame(first, data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(96, 0, 0), RADIUS));
        assertEquals(1, data.settlements().size());

        Settlement second = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(97, 64, 0), RADIUS);
        assertNotEquals(first.id(), second.id());
        assertEquals(2, data.settlements().size());
        assertEquals(new BlockPos(0, 64, 0), first.center());
        assertEquals(first, data.settlement(first.id()).orElseThrow());
    }

    @Test
    void otherDimensionNeverMerges() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO, RADIUS);
        Settlement b = data.registerSettlement(SettlementKind.VILLAGE, Level.NETHER, BlockPos.ZERO, RADIUS);
        assertNotEquals(a.id(), b.id());
        assertEquals(b, data.settlementAt(Level.NETHER, new BlockPos(5, 0, 5), RADIUS).orElseThrow());
    }

    @Test
    void nearestCentreWinsOnOverlap() {
        GarrisonData data = new GarrisonData();
        Settlement west = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, new BlockPos(-100, 64, 0), RADIUS);
        Settlement east = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, new BlockPos(100, 64, 0), RADIUS);
        assertNotEquals(west.id(), east.id());
        assertEquals(west, data.settlementAt(Level.OVERWORLD, new BlockPos(-10, 64, 0), RADIUS).orElseThrow());
        assertEquals(east, data.settlementAt(Level.OVERWORLD, new BlockPos(10, 64, 0), RADIUS).orElseThrow());
        assertTrue(data.settlementAt(Level.OVERWORLD, new BlockPos(0, 64, 300), RADIUS).isEmpty());
    }

    @Test
    void commanderRankIsPermanent() {
        GarrisonData data = new GarrisonData();
        UUID p = UUID.randomUUID();
        data.updateStanding(p, s -> s.withCommander(true).withReputation(150));
        data.updateStanding(p, s -> s.withCommander(false).withReputation(-50));
        assertTrue(data.standing(p).commander());
        assertEquals(-50, data.standing(p).reputation());
        data.updateStanding(p, s -> PlayerStanding.EMPTY);
        assertTrue(data.standing(p).commander());
        assertEquals(PlayerStanding.EMPTY, data.standing(UUID.randomUUID()));
    }

    @Test
    void territoriesAndDirtyFlag() {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO, RADIUS);
        data.setDirty(false);
        Territory t = Territory.create(UUID.randomUUID(), "Gate", s.id(), UUID.randomUUID());
        data.putTerritory(t);
        assertTrue(data.isDirty());
        assertEquals(List.of(t), List.copyOf(data.territoriesOf(s.id())));
        assertTrue(data.territoriesOf(UUID.randomUUID()).isEmpty());
        data.setDirty(false);
        data.removeTerritory(t.id());
        assertTrue(data.isDirty());
        assertTrue(data.territory(t.id()).isEmpty());
    }

    @Test
    void codecRoundTrip() {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(5, 64, -5), RADIUS);
        UUID owner = UUID.randomUUID();
        data.putTerritory(Territory.create(UUID.randomUUID(), "Gate", s.id(), owner)
                .withAreas(List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(0, 0, 0, 3, 3, 3)))));
        data.updateStanding(owner, p -> p.withCommander(true).withReputation(42));

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(data.settlements(), back.settlements());
        assertEquals(List.copyOf(data.territoriesOf(s.id())), List.copyOf(back.territoriesOf(s.id())));
        assertEquals(data.standing(owner), back.standing(owner));
    }
}
