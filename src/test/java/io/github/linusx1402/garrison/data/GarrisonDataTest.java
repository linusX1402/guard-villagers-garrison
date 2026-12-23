package io.github.linusx1402.garrison.data;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.model.*;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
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

    @Test
    void blockedMarksFollowTheTerritoryAndAreNotSaved() {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, BlockPos.ZERO, RADIUS);
        Post post = new Post(UUID.randomUUID(), new BlockPos(3, 64, 3), "Gate");
        PatrolRoute route = new PatrolRoute(UUID.randomUUID(), "Wall", List.of(new BlockPos(0, 64, 0), new BlockPos(9, 64, 0)));
        Territory t = Territory.create(UUID.randomUUID(), "Gate", s.id(), UUID.randomUUID())
                .withPosts(List.of(post)).withRoutes(List.of(route));
        data.putTerritory(t);

        data.markBlocked(t.id(), new BlockedSpot(post.id(), BlockedSpot.POST, post.pos(), "no_floor"));
        data.markBlocked(t.id(), new BlockedSpot(route.id(), 1, new BlockPos(9, 64, 0), "no_headroom"));
        // A mark for a spot the territory does not have (wrong position) is ignored.
        data.markBlocked(t.id(), new BlockedSpot(route.id(), 0, new BlockPos(1, 64, 0), "no_floor"));
        assertEquals(2, data.blocked(t.id()).size());
        // Marking again replaces the old reason.
        data.markBlocked(t.id(), new BlockedSpot(post.id(), BlockedSpot.POST, post.pos(), "no_headroom"));
        assertEquals(2, data.blocked(t.id()).size());
        assertTrue(data.blocked(t.id()).contains(new BlockedSpot(post.id(), BlockedSpot.POST, post.pos(), "no_headroom")));

        // Not saved: an old or new save carries no marks.
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        assertFalse(json.toString().contains("blocked"));
        assertTrue(GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().blocked(t.id()).isEmpty());

        // Editing the territory: the moved post loses its mark, the untouched route point keeps its.
        data.putTerritory(t.withPosts(List.of(new Post(post.id(), new BlockPos(4, 64, 3), "Gate"))));
        assertEquals(List.of(new BlockedSpot(route.id(), 1, new BlockPos(9, 64, 0), "no_headroom")), data.blocked(t.id()));
        data.clearBlocked(t.id(), route.id(), 1);
        assertTrue(data.blocked(t.id()).isEmpty());

        data.markBlocked(t.id(), new BlockedSpot(route.id(), 0, new BlockPos(0, 64, 0), "no_floor"));
        data.removeTerritory(t.id());
        assertTrue(data.blocked(t.id()).isEmpty());
    }

    @Test
    void tombstonesRoundTripAndArePruned() {
        GarrisonData data = new GarrisonData();
        UUID old = UUID.randomUUID();
        UUID recent = UUID.randomUUID();
        UUID settlement = UUID.randomUUID();
        GlobalPos centre = GlobalPos.of(Level.OVERWORLD, new BlockPos(10, 64, -20));
        data.addTombstone(old, settlement, centre, 1000);
        data.addTombstone(recent, settlement, centre, 1000 + 20 * Tombstone.DAY_TICKS);

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(new Tombstone(old, settlement, centre, 1000), back.tombstone(old).orElseThrow());
        assertEquals(2, back.tombstones().size());

        long now = 1000 + 31 * Tombstone.DAY_TICKS;
        assertEquals(0, back.pruneTombstones(1000 + 30 * Tombstone.DAY_TICKS, 30), "exactly 30 days old is kept");
        assertEquals(1, back.pruneTombstones(now, 30));
        assertTrue(back.tombstone(old).isEmpty());
        assertTrue(back.tombstone(recent).isPresent());
    }

    @Test
    void dataWithoutTombstonesLoads() {
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, new GarrisonData()).getOrThrow();
        var old = json.getAsJsonObject();
        old.remove("tombstones");
        assertTrue(GarrisonData.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow().tombstones().isEmpty());
    }
}
