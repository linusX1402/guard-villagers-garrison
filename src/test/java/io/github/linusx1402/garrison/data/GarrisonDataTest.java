package io.github.linusx1402.garrison.data;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.settlement.SettlementNaming;
import io.github.linusx1402.garrison.settlement.WaystoneLookup;
import io.github.linusx1402.garrison.settlement.WaystonesCompat;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.settlement.Zone;
import java.util.List;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class GarrisonDataTest {

    @Test
    void settlementMergesByClaimedChunk() {
        GarrisonData data = new GarrisonData();
        Settlement first = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, new BlockPos(0, 64, 0));

        // Same chunk and a chunk of the 3x3 default land: the owner comes back.
        assertSame(first, data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(15, 70, 15)));
        assertSame(first, data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(16, 0, 0)));
        assertEquals(1, data.settlements().size());

        // Clear of the claim: a new settlement; the first keeps its ID and centre.
        Settlement second = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(97, 64, 0));
        assertNotEquals(first.id(), second.id());
        assertEquals(2, data.settlements().size());
        assertEquals(new BlockPos(0, 64, 0), first.center());
        assertEquals(first, data.settlement(first.id()).orElseThrow());
    }

    @Test
    void otherDimensionNeverMerges() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO);
        Settlement b = data.registerSettlement(SettlementKind.VILLAGE, Level.NETHER, BlockPos.ZERO);
        assertNotEquals(a.id(), b.id());
        assertEquals(b, data.settlementAt(Level.NETHER, new BlockPos(5, 0, 5)).orElseThrow());
    }

    @Test
    void claimedChunkDecidesTheOwner() {
        GarrisonData data = new GarrisonData();
        Settlement west = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, new BlockPos(-100, 64, 0));
        Settlement east = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, new BlockPos(100, 64, 0));
        assertNotEquals(west.id(), east.id());
        assertEquals(west, data.settlementAt(Level.OVERWORLD, new BlockPos(-90, 64, 0)).orElseThrow());
        assertEquals(east, data.settlementAt(Level.OVERWORLD, new BlockPos(110, 64, 0)).orElseThrow());
        assertTrue(data.settlementAt(Level.OVERWORLD, new BlockPos(0, 64, 0)).isEmpty(), "between the claims nobody owns");
        assertTrue(data.settlementAt(Level.OVERWORLD, new BlockPos(0, 64, 300)).isEmpty());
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
        Settlement s = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO);
        data.setDirty(false);
        Territory t = Territory.create(UUID.randomUUID(), "Gate", s.id());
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
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(5, 64, -5));
        UUID owner = UUID.randomUUID();
        data.putTerritory(Territory.create(UUID.randomUUID(), "Gate", s.id())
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
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, BlockPos.ZERO);
        Post post = new Post(UUID.randomUUID(), new BlockPos(3, 64, 3), "Gate");
        PatrolRoute route = new PatrolRoute(UUID.randomUUID(), "Wall", List.of(new BlockPos(0, 64, 0), new BlockPos(9, 64, 0)));
        Territory t = Territory.create(UUID.randomUUID(), "Gate", s.id())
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

    @Test
    void settlementNamesRoundTrip() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO);
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(500, 64, 0));
        assertFalse(data.name(a.id()).isEmpty());
        assertEquals(NameSource.GENERATED, data.names(a.id()).source());
        assertNotEquals(Names.key(data.name(a.id())), Names.key(data.name(b.id())));
        data.setCustomName(b.id(), "Burg Eisenwacht");
        data.setGivenWaystoneName("w-1", "Rastplatz");

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(data.names(a.id()), back.names(a.id()));
        assertEquals(data.names(b.id()), back.names(b.id()));
        assertEquals("Burg Eisenwacht", back.name(b.id()));
        assertEquals(NameSource.CUSTOM, back.names(b.id()).source());
        assertEquals(Optional.of("Rastplatz"), back.givenWaystoneName("w-1"));
        assertEquals(NameSource.GENERATED, back.names(a.id()).source());
    }

    @Test
    void dataWithoutNamesLoadsAndGetsStableNames() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO);
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.NETHER, BlockPos.ZERO);
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        json.remove("settlement_names");
        GarrisonData old = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(old.isDirty(), "names were added, so the data is saved again");
        assertEquals(2, old.settlements().size());
        String nameA = old.name(a.id());
        String nameB = old.name(b.id());
        assertFalse(nameA.isEmpty());
        assertNotEquals(Names.key(nameA), Names.key(nameB));
        assertEquals(NameSource.GENERATED, old.names(a.id()).source());

        var again = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, old).getOrThrow();
        GarrisonData twice = GarrisonData.CODEC.parse(JsonOps.INSTANCE, again).getOrThrow();
        assertEquals(nameA, twice.name(a.id()));
        assertEquals(nameB, twice.name(b.id()));
        assertFalse(twice.isDirty(), "nothing new to save");

        // A broken entry is skipped leniently and the settlement is named again.
        var broken = again.getAsJsonObject();
        broken.add("settlement_names", new com.google.gson.JsonPrimitive("junk"));
        assertFalse(GarrisonData.CODEC.parse(JsonOps.INSTANCE, broken).getOrThrow().name(a.id()).isEmpty());
    }

    @Test
    void refreshGivesTheSettlementNameToAnAutomaticWaystone() {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO);
        String generated = data.name(s.id());
        java.util.List<WaystoneLookup.Waystone> stones = new java.util.ArrayList<>();
        java.util.List<String> renames = new java.util.ArrayList<>();
        WaystoneLookup fake = new WaystoneLookup() {
            @Override public java.util.List<Waystone> all(net.minecraft.server.MinecraftServer server) { return stones; }
            @Override public java.util.Set<String> automaticNames(net.minecraft.server.MinecraftServer server) { return java.util.Set.of("Mühlenrast"); }
            @Override public boolean rename(net.minecraft.server.MinecraftServer server, String id, String name) {
                renames.add(name);
                stones.replaceAll(w -> w.id().equals(id) ? new Waystone(id, w.dimension(), w.pos(), name) : w);
                return true;
            }
        };
        WaystonesCompat compat = new WaystonesCompat(fake);

        stones.add(new WaystoneLookup.Waystone("w1", Level.OVERWORLD, new BlockPos(10, 70, 10), "Mühlenrast"));
        SettlementNaming.refresh(data, compat, null, s);
        assertEquals(generated, data.name(s.id()), "the settlement keeps its own name");
        assertEquals(java.util.List.of(generated), renames, "the waystone takes it");
        assertEquals(Optional.of(generated), data.givenWaystoneName("w1"));

        // the settlement is renamed: the waystone that still carries our name follows
        data.setCustomName(s.id(), "Mein Dorf");
        SettlementNaming.refresh(data, compat, null, s);
        assertEquals("Mein Dorf", stones.get(0).name());
        assertEquals(Optional.of("Mein Dorf"), data.givenWaystoneName("w1"));

        // blank rename: the generated name again, on the waystone too
        data.setCustomName(s.id(), "");
        SettlementNaming.refresh(data, compat, null, s);
        assertEquals(generated, stones.get(0).name());

        // a player types a name: no later refresh overwrites it
        stones.set(0, new WaystoneLookup.Waystone("w1", Level.OVERWORLD, new BlockPos(10, 70, 10), "Mein Turm"));
        data.setCustomName(s.id(), "Neuer Name");
        SettlementNaming.refresh(data, compat, null, s);
        assertEquals("Mein Turm", stones.get(0).name());

        // a lookup that fails keeps what is stored
        data.setGivenWaystoneName("w1", "Alt");
        SettlementNaming.refresh(data, new WaystonesCompat(server -> { throw new IllegalStateException(); }), null, s);
        assertEquals(Optional.of("Alt"), data.givenWaystoneName("w1"));
    }

    @Test
    void givenWaystoneNamesRoundTripAndDirtyOnlyOnChange() {
        GarrisonData data = new GarrisonData();
        data.setGivenWaystoneName("w1", "Dorf");
        assertTrue(data.isDirty());
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(Optional.of("Dorf"), back.givenWaystoneName("w1"));
        assertEquals(Optional.empty(), back.givenWaystoneName("other"));
        assertFalse(back.isDirty(), "loading changes nothing");
        back.setGivenWaystoneName("w1", "Dorf");
        assertFalse(back.isDirty(), "the same name is no change");
        back.setGivenWaystoneName("w1", "Neu");
        assertTrue(back.isDirty());
    }

    @Test
    void aMissingOrBrokenWaystoneNamesKeyLoadsEmpty() {
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, new GarrisonData()).getOrThrow().getAsJsonObject();
        json.remove("waystone_names");
        assertEquals(Optional.empty(), GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().givenWaystoneName("w1"));
        json.add("waystone_names", new com.google.gson.JsonPrimitive("junk"));
        assertEquals(Optional.empty(), GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().givenWaystoneName("w1"));
        var mixed = new com.google.gson.JsonArray();
        var good = new com.google.gson.JsonObject();
        good.addProperty("id", "w1");
        good.addProperty("name", "Dorf");
        mixed.add(good);
        mixed.add(new com.google.gson.JsonPrimitive(7));
        json.add("waystone_names", mixed);
        assertEquals(Optional.of("Dorf"), GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().givenWaystoneName("w1"), "a bad entry is skipped");
    }

    @Test
    void oldWorldWaystoneNameBecomesTheCustomName() {
        var shown = new com.google.gson.JsonObject();
        shown.addProperty("generated", "Gen");
        shown.addProperty("waystone", "Rastplatz");
        assertEquals(new SettlementName("Gen", "Rastplatz"), SettlementName.CODEC.parse(JsonOps.INSTANCE, shown).getOrThrow(), "it showed that name, so it keeps it");
        var typed = new com.google.gson.JsonObject();
        typed.addProperty("generated", "Gen");
        typed.addProperty("waystone", "Rastplatz");
        typed.addProperty("custom", "Mein Dorf");
        assertEquals("Mein Dorf", SettlementName.CODEC.parse(JsonOps.INSTANCE, typed).getOrThrow().custom(), "a custom name was shown before and still is");
        var written = SettlementName.CODEC.encodeStart(JsonOps.INSTANCE, new SettlementName("Gen", "Rastplatz")).getOrThrow().getAsJsonObject();
        assertFalse(written.has("waystone"), "the old field is not written again");
        assertFalse(written.has("given"), "no longer written");
    }

    // ---- board bindings (M2-S3) -----------------------------------------------------------------------------

    @Test
    void boardBindingsRoundTrip() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, BlockPos.ZERO);
        Settlement b = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, new BlockPos(1000, 64, 0));
        BlockPos boardA = new BlockPos(150, 64, 0);
        BlockPos boardB = new BlockPos(1150, 64, 0);
        data.bind(Level.OVERWORLD, boardA, a.id());
        data.bind(Level.OVERWORLD, boardB, b.id());
        data.bind(Level.NETHER, boardA, b.id());
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(a.id(), back.binding(Level.OVERWORLD, boardA).orElseThrow());
        assertEquals(b.id(), back.binding(Level.OVERWORLD, boardB).orElseThrow());
        assertEquals(b.id(), back.binding(Level.NETHER, boardA).orElseThrow(), "the dimension is part of the key");
        assertTrue(back.binding(Level.OVERWORLD, boardA.east()).isEmpty());
        back.unbind(Level.OVERWORLD, boardA);
        assertTrue(back.binding(Level.OVERWORLD, boardA).isEmpty());
        assertTrue(back.settlement(a.id()).isPresent(), "unbinding keeps the settlement");
    }

    @Test
    void dataWithoutBindingsLoads() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, BlockPos.ZERO);
        data.bind(Level.OVERWORLD, new BlockPos(150, 64, 0), a.id());
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        assertTrue(json.has("board_bindings"));
        json.remove("board_bindings");
        GarrisonData old = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(old.binding(Level.OVERWORLD, new BlockPos(150, 64, 0)).isEmpty());
        assertEquals(1, old.settlements().size());
        json.add("board_bindings", new com.google.gson.JsonPrimitive("junk"));
        assertEquals(1, GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().settlements().size(), "junk is skipped leniently");
    }

    @Test
    void bindingsToMissingSettlementsAreDroppedOnLoad() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, BlockPos.ZERO);
        data.bind(Level.OVERWORLD, new BlockPos(150, 64, 0), a.id());
        data.bind(Level.OVERWORLD, new BlockPos(160, 64, 0), UUID.randomUUID());
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(back.binding(Level.OVERWORLD, new BlockPos(150, 64, 0)).isPresent());
        assertTrue(back.binding(Level.OVERWORLD, new BlockPos(160, 64, 0)).isEmpty());
    }

    @Test
    void unbindAllDropsOnlyThatSettlement() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, BlockPos.ZERO);
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(1000, 64, 0));
        data.bind(Level.OVERWORLD, new BlockPos(150, 64, 0), a.id());
        data.bind(Level.OVERWORLD, new BlockPos(-150, 64, 0), a.id());
        data.bind(Level.OVERWORLD, new BlockPos(1150, 64, 0), b.id());
        assertEquals(2, data.unbindAll(a.id()));
        assertTrue(data.binding(Level.OVERWORLD, new BlockPos(150, 64, 0)).isEmpty());
        assertTrue(data.binding(Level.OVERWORLD, new BlockPos(-150, 64, 0)).isEmpty());
        assertEquals(b.id(), data.binding(Level.OVERWORLD, new BlockPos(1150, 64, 0)).orElseThrow());
        assertEquals(0, data.unbindAll(a.id()));
    }

    @Test
    void removeSettlementDropsItsDataAndKeepsTheRest() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO);
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(1000, 64, 0));
        UUID player = UUID.randomUUID();
        data.setCustomName(a.id(), "Hohenbrück");
        data.bind(Level.OVERWORLD, new BlockPos(150, 64, 0), a.id());
        data.bind(Level.OVERWORLD, new BlockPos(1150, 64, 0), b.id());
        data.recordActivity(player, a.id(), LogKind.TRADE, 1, 10);
        data.recordActivity(player, b.id(), LogKind.TRADE, 1, 10);
        data.updateStanding(player, s -> s.withCommander(true));
        UUID gone = UUID.randomUUID();
        data.addTombstone(gone, a.id(), GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), 5);
        Territory left = Territory.create(UUID.randomUUID(), "Gate", a.id());
        data.putTerritory(left);

        assertTrue(data.removeSettlement(a.id()));
        assertFalse(data.removeSettlement(a.id()), "a second removal finds nothing");
        assertTrue(data.settlement(a.id()).isEmpty());
        assertTrue(data.settlementAt(Level.OVERWORLD, new BlockPos(5, 64, 5)).isEmpty(), "the index forgot it");
        assertTrue(data.territory(left.id()).isEmpty(), "a territory left over goes with it");
        assertTrue(data.names(a.id()).custom().isEmpty(), "its custom name is gone");
        assertTrue(data.binding(Level.OVERWORLD, new BlockPos(150, 64, 0)).isEmpty());
        assertTrue(data.recentActivity(player, a.id()).isEmpty());
        // Everything of the other settlement, and the per-player and per-territory records, stay.
        assertTrue(data.settlement(b.id()).isPresent());
        assertTrue(data.binding(Level.OVERWORLD, new BlockPos(1150, 64, 0)).isPresent());
        assertFalse(data.recentActivity(player, b.id()).isEmpty());
        assertTrue(data.standing(player).commander());
        assertEquals(BlockPos.ZERO, data.tombstone(gone).orElseThrow().centre().pos());
    }

    @Test
    void dissolvedVillageMarksRoundTripAndOldDataLoads() {
        GarrisonData data = new GarrisonData();
        data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, BlockPos.ZERO);
        BlockPos bell = new BlockPos(500, 64, 500);
        assertFalse(data.isDissolved(Level.OVERWORLD, bell));
        data.markDissolved(Level.OVERWORLD, bell);
        assertTrue(data.isDissolved(Level.OVERWORLD, bell.offset(5, 0, 5)));
        assertTrue(data.isDissolved(Level.OVERWORLD, bell.offset(16, 0, 0)), "next chunk: bell or middle of the same square");
        assertFalse(data.isDissolved(Level.OVERWORLD, bell.offset(32, 0, 0)), "two chunks away");
        assertTrue(data.isDissolvedIn(Level.OVERWORLD, new net.minecraft.world.level.levelgen.structure.BoundingBox(bell.getX() - 60, 0, bell.getZ() - 60, bell.getX() + 1, 0, bell.getZ() + 1)));
        assertFalse(data.isDissolvedIn(Level.OVERWORLD, new net.minecraft.world.level.levelgen.structure.BoundingBox(bell.getX() + 1, 0, bell.getZ(), bell.getX() + 60, 0, bell.getZ() + 60)));
        assertFalse(data.isDissolved(Level.NETHER, bell), "other dimension");

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        assertTrue(json.has("dissolved_villages"));
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(back.isDissolved(Level.OVERWORLD, bell));
        back.clearDissolved(Level.OVERWORLD, bell.offset(-4, 0, -4));
        assertFalse(back.isDissolved(Level.OVERWORLD, bell), "a board used there clears it");

        json.remove("dissolved_villages");
        GarrisonData old = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertFalse(old.isDissolved(Level.OVERWORLD, bell));
        assertEquals(1, old.settlements().size());
        json.add("dissolved_villages", new com.google.gson.JsonPrimitive("junk"));
        assertEquals(1, GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().settlements().size(), "junk is skipped leniently");
    }

    @Test
    void dissolvedVillageMarksAreCapped() {
        GarrisonData data = new GarrisonData();
        for (int i = 0; i < GarrisonData.MAX_DISSOLVED + 5; i++) data.markDissolved(Level.OVERWORLD, new BlockPos(i * 1000, 64, 0));
        assertFalse(data.isDissolved(Level.OVERWORLD, BlockPos.ZERO), "the oldest went");
        assertTrue(data.isDissolved(Level.OVERWORLD, new BlockPos((GarrisonData.MAX_DISSOLVED + 4) * 1000, 64, 0)));
    }

    private static RosterEntry rosterEntry(UUID guard, java.util.Optional<UUID> owner, java.util.Optional<UUID> settlement) {
        return new RosterEntry(guard, "Hilde", owner, settlement, GuardRole.STAY, java.util.Optional.empty(),
                GlobalPos.of(Level.OVERWORLD, new BlockPos(3, 64, 4)), 500L, settlement.isPresent() ? 400L : 0L, false, true);
    }

    @Test
    void rosterRoundTripsAndOldDataLoads() {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, BlockPos.ZERO);
        UUID owner = UUID.randomUUID();
        RosterEntry personal = rosterEntry(UUID.randomUUID(), java.util.Optional.of(owner), java.util.Optional.empty());
        RosterEntry member = rosterEntry(UUID.randomUUID(), java.util.Optional.empty(), java.util.Optional.of(s.id()));
        data.setDirty(false);
        data.putRoster(personal);
        assertTrue(data.isDirty());
        data.putRoster(member);

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        assertTrue(json.has("roster"));
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(List.of(personal), back.personalGuards(owner));
        assertEquals(List.of(personal), back.ownedGuards(owner));
        assertEquals(List.of(member), back.members(s.id()));
        assertEquals(member, back.rosterEntry(member.guard()).orElseThrow());
        var nbt = GarrisonData.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, data).getOrThrow();
        assertEquals(List.of(member), GarrisonData.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, nbt).getOrThrow().members(s.id()));

        // An M3a-base save has no roster.
        json.remove("roster");
        GarrisonData old = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(old.personalGuards(owner).isEmpty() && old.members(s.id()).isEmpty());
        assertEquals(1, old.settlements().size());

        // Junk: not a list at all, or bad entries in the list. The rest of the data stays.
        json.add("roster", new com.google.gson.JsonPrimitive("junk"));
        GarrisonData junk = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(1, junk.settlements().size());
        assertTrue(junk.members(s.id()).isEmpty());
        var list = new com.google.gson.JsonArray();
        list.add(new com.google.gson.JsonPrimitive(7));
        list.add(new com.google.gson.JsonObject());
        list.add(RosterEntry.CODEC.encodeStart(JsonOps.INSTANCE, member).getOrThrow());
        json.add("roster", list);
        GarrisonData partly = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(List.of(member), partly.members(s.id()), "bad entries are skipped one by one");
        assertEquals(1, partly.settlements().size());

        data.setDirty(false);
        data.removeRoster(personal.guard());
        assertTrue(data.isDirty());
        assertTrue(data.personalGuards(owner).isEmpty());
    }

    @Test
    void rosterEntriesOfMissingSettlementsAreFixedOnLoad() {
        GarrisonData data = new GarrisonData();
        UUID gone = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        RosterEntry ownedMember = rosterEntry(UUID.randomUUID(), java.util.Optional.of(owner), java.util.Optional.of(gone));
        RosterEntry villageGuard = rosterEntry(UUID.randomUUID(), java.util.Optional.empty(), java.util.Optional.of(gone));
        data.putRoster(ownedMember);
        data.putRoster(villageGuard);

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(back.isDirty(), "fixed on load, so it is saved");
        // M3c-S3: unowned members are strays and leave the roster; owned ones stay as they are until the guard loads,
        // where DutyState.repair applies the dissolve fallback rule. Nothing turns into a personal guard on load.
        assertEquals(List.of(back.rosterEntry(ownedMember.guard()).orElseThrow()), back.members(gone));
        assertEquals(ownedMember, back.rosterEntry(ownedMember.guard()).orElseThrow());
        assertTrue(back.personalGuards(owner).isEmpty());
        assertTrue(back.rosterEntry(villageGuard.guard()).isEmpty());
    }

    @Test
    void pendingUnassignsRoundTripArePrunedDroppedWithTheRosterAndOldDataLoads() {
        GarrisonData data = new GarrisonData();
        PendingUnassign old = new PendingUnassign(UUID.randomUUID(), 1000);
        PendingUnassign recent = new PendingUnassign(UUID.randomUUID(), 1000 + 20 * Tombstone.DAY_TICKS);
        data.setDirty(false);
        data.putPendingUnassign(old);
        assertTrue(data.isDirty());
        data.putPendingUnassign(recent);

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(old, back.pendingUnassign(old.guard()).orElseThrow());
        assertEquals(recent, back.pendingUnassign(recent.guard()).orElseThrow());
        var nbt = GarrisonData.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, data).getOrThrow();
        assertEquals(recent, GarrisonData.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, nbt).getOrThrow().pendingUnassign(recent.guard()).orElseThrow());

        assertEquals(0, back.prunePendingUnassigns(1000 + 30 * Tombstone.DAY_TICKS, 30), "exactly 30 days old is kept");
        // An old record of a guard still on the roster stays until it is applied or the entry is gone.
        back.putRoster(rosterEntry(old.guard(), java.util.Optional.of(new UUID(7, 7)), java.util.Optional.empty()));
        assertEquals(0, back.prunePendingUnassigns(1000 + 31 * Tombstone.DAY_TICKS, 30), "the roster entry still exists");
        assertTrue(back.pendingUnassign(old.guard()).isPresent());
        back.putRoster(rosterEntry(old.guard(), java.util.Optional.of(new UUID(7, 7)), java.util.Optional.empty()));
        back.putPendingUnassign(old);
        back.removeRoster(old.guard());
        back.putPendingUnassign(old);
        assertEquals(1, back.prunePendingUnassigns(1000 + 31 * Tombstone.DAY_TICKS, 30), "no roster entry: the old record goes");
        assertTrue(back.pendingUnassign(old.guard()).isEmpty());
        back.setDirty(false);
        back.removeRoster(recent.guard());
        assertTrue(back.isDirty() && back.pendingUnassign(recent.guard()).isEmpty(), "leaving the roster drops the record");

        // A save from before this change has no pending_unassigns; junk entries are skipped.
        json.remove("pending_unassigns");
        assertTrue(GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().pendingUnassign(old.guard()).isEmpty());
        var list = new com.google.gson.JsonArray();
        list.add(new com.google.gson.JsonPrimitive("junk"));
        list.add(PendingUnassign.CODEC.encodeStart(JsonOps.INSTANCE, old).getOrThrow());
        json.add("pending_unassigns", list);
        GarrisonData lenient = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(old, lenient.pendingUnassign(old.guard()).orElseThrow());
    }

    @Test
    void dissolveOutcomesRoundTripArePrunedAndOldDataLoads() {
        GarrisonData data = new GarrisonData();
        UUID settlement = UUID.randomUUID();
        GlobalPos centre = GlobalPos.of(Level.OVERWORLD, new BlockPos(10, 64, -20));
        DissolveOutcome old = new DissolveOutcome(UUID.randomUUID(), io.github.linusx1402.garrison.rules.DissolveRule.Outcome.PERSONAL, settlement, centre, 1000);
        DissolveOutcome recent = new DissolveOutcome(UUID.randomUUID(), io.github.linusx1402.garrison.rules.DissolveRule.Outcome.STRAY, settlement, centre, 1000 + 20 * Tombstone.DAY_TICKS);
        data.setDirty(false);
        data.putDissolveOutcome(old);
        assertTrue(data.isDirty());
        data.putDissolveOutcome(recent);

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(old, back.dissolveOutcome(old.guard()).orElseThrow());
        assertEquals(recent, back.dissolveOutcome(recent.guard()).orElseThrow());
        var nbt = GarrisonData.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, data).getOrThrow();
        assertEquals(recent, GarrisonData.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, nbt).getOrThrow().dissolveOutcome(recent.guard()).orElseThrow());

        assertEquals(0, back.pruneDissolveOutcomes(1000 + 30 * Tombstone.DAY_TICKS, 30), "exactly 30 days old is kept");
        assertEquals(1, back.pruneDissolveOutcomes(1000 + 31 * Tombstone.DAY_TICKS, 30));
        assertTrue(back.dissolveOutcome(old.guard()).isEmpty());
        back.setDirty(false);
        back.removeDissolveOutcome(recent.guard());
        assertTrue(back.isDirty() && back.dissolveOutcome(recent.guard()).isEmpty());

        // A save from before M3c-S3 has no dissolve_outcomes.
        json.remove("dissolve_outcomes");
        GarrisonData before = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(before.dissolveOutcome(old.guard()).isEmpty());
        // Junk: not a list, or a broken entry (unknown outcome, missing centre) next to a good one. The rest stays.
        json.add("dissolve_outcomes", new com.google.gson.JsonPrimitive("junk"));
        assertTrue(GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().dissolveOutcome(old.guard()).isEmpty());
        var list = new com.google.gson.JsonArray();
        var badOutcome = DissolveOutcome.CODEC.encodeStart(JsonOps.INSTANCE, old).getOrThrow().getAsJsonObject();
        badOutcome.addProperty("outcome", "exploded");
        list.add(badOutcome);
        var noCentre = DissolveOutcome.CODEC.encodeStart(JsonOps.INSTANCE, old).getOrThrow().getAsJsonObject();
        noCentre.remove("centre");
        list.add(noCentre);
        list.add(DissolveOutcome.CODEC.encodeStart(JsonOps.INSTANCE, recent).getOrThrow());
        json.add("dissolve_outcomes", list);
        GarrisonData partly = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(partly.dissolveOutcome(old.guard()).isEmpty(), "broken entries are skipped");
        assertEquals(recent, partly.dissolveOutcome(recent.guard()).orElseThrow());
    }

    @Test
    void removeSettlementUpdatesTheRoster() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, BlockPos.ZERO);
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(1000, 64, 0));
        UUID owner = UUID.randomUUID();
        RosterEntry ownedMember = rosterEntry(UUID.randomUUID(), java.util.Optional.of(owner), java.util.Optional.of(a.id()));
        RosterEntry villageGuard = rosterEntry(UUID.randomUUID(), java.util.Optional.empty(), java.util.Optional.of(a.id()));
        RosterEntry other = rosterEntry(UUID.randomUUID(), java.util.Optional.empty(), java.util.Optional.of(b.id()));
        data.putRoster(ownedMember);
        data.putRoster(villageGuard);
        data.putRoster(other);

        assertTrue(data.removeSettlement(a.id()));
        assertTrue(data.members(a.id()).isEmpty());
        assertEquals(1, data.personalGuards(owner).size());
        assertTrue(data.rosterEntry(villageGuard.guard()).isEmpty());
        assertEquals(List.of(other), data.members(b.id()));
    }

    @Test
    void pruneRosterMarksDirty() {
        GarrisonData data = new GarrisonData();
        UUID owner = UUID.randomUUID();
        RosterEntry e = rosterEntry(UUID.randomUUID(), java.util.Optional.of(owner), java.util.Optional.empty());
        data.putRoster(e);
        data.setDirty(false);
        assertEquals(0, data.pruneRoster(600L, 1000L, id -> false));
        assertFalse(data.isDirty());
        assertEquals(1, data.pruneRoster(5000L, 1000L, id -> false));
        assertTrue(data.isDirty());
        assertTrue(data.personalGuards(owner).isEmpty());
    }

    /** M4-S2: camps are saved by owner; put replaces, remove deletes, the AI view stays the same object until a change. */
    @Test
    void campsRoundTripAndViewsFollowChanges() {
        GarrisonData data = new GarrisonData();
        UUID owner = UUID.randomUUID();
        Camp camp = new Camp(UUID.randomUUID(), GlobalPos.of(Level.NETHER, new BlockPos(10, 70, -4)),
                CircleArea.of(10, -4, 12, 68, 76), List.of(new Post(UUID.randomUUID(), new BlockPos(12, 70, -4), "Camp post 1")));
        data.setDirty(false);
        data.putCamp(owner, camp);
        assertTrue(data.isDirty());
        assertEquals(camp, data.camp(owner).orElseThrow());
        Territory view = data.campView(owner).orElseThrow();
        assertSame(view, data.campView(owner).orElseThrow(), "same object while the camp is unchanged");
        assertEquals(camp.id(), view.id());
        assertEquals(camp.posts(), view.posts());
        // Territory gives unnamed areas a default name; only the id and the shape matter here.
        assertEquals(List.of(camp.areaId()), view.areas().stream().map(AreaEntry::id).toList());
        assertEquals(List.of(camp.area()), view.areas().stream().map(AreaEntry::area).toList());
        assertTrue(data.territory(camp.id()).isEmpty(), "the view is never registered as a territory");

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(camp, back.camp(owner).orElseThrow());

        Camp moved = camp.withArea(RectArea.of(0, 60, 0, 5, 66, 5));
        data.putCamp(owner, moved);
        assertNotSame(view, data.campView(owner).orElseThrow(), "an edited camp is a new zone");
        assertEquals(Optional.of(moved), data.removeCamp(owner));
        assertTrue(data.camp(owner).isEmpty() && data.campView(owner).isEmpty());
        assertTrue(data.removeCamp(owner).isEmpty());
    }

    @Test
    void dataWithoutCampsLoadsAndBadCampEntriesAreSkipped() {
        GarrisonData data = new GarrisonData();
        UUID good = UUID.randomUUID();
        Camp camp = new Camp(UUID.randomUUID(), GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), CircleArea.of(0, 0, 5, 60, 66), List.of());
        data.putCamp(good, camp);
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();

        var old = json.deepCopy();
        old.remove("camps");
        assertTrue(GarrisonData.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow().camps().isEmpty());

        var bad = new com.google.gson.JsonObject();
        bad.addProperty("owner", "not-a-uuid");
        json.getAsJsonArray("camps").add(bad);
        json.getAsJsonArray("camps").add(new com.google.gson.JsonPrimitive("junk"));
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(java.util.Map.of(good, camp), back.camps());

        var broken = json.deepCopy();
        broken.addProperty("camps", 42);
        assertTrue(GarrisonData.CODEC.parse(JsonOps.INSTANCE, broken).getOrThrow().camps().isEmpty(), "a malformed field falls back to none");
    }

    @Test
    void settlementAccessRoundTripAndOwnedCount() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO);
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(500, 64, 0));
        UUID owner = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        assertEquals(SettlementAccess.NONE, data.access(a.id()));
        data.setAccess(UUID.randomUUID(), SettlementAccess.NONE.withOwner(Optional.of(owner)));
        assertEquals(0, data.ownedCount(owner), "unknown settlement is ignored");
        data.setAccess(a.id(), SettlementAccess.NONE.withOwner(Optional.of(owner)).withWhitelisted(friend));
        data.setAccess(b.id(), SettlementAccess.NONE.withOwner(Optional.of(owner)));
        assertEquals(2, data.ownedCount(owner));
        assertEquals(0, data.ownedCount(friend));

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(data.access(a.id()), back.access(a.id()));
        assertEquals(2, back.ownedCount(owner));

        data.setAccess(b.id(), SettlementAccess.NONE);
        assertEquals(1, data.ownedCount(owner));
    }

    @Test
    void oldSaveWithoutAccessKeyLoadsUnowned() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO);
        var old = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        old.remove("settlement_access");
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
        assertEquals(1, back.settlements().size());
        assertEquals(SettlementAccess.NONE, back.access(a.id()));
    }

    @Test
    void badAccessEntryKeepsTheOthersAndUnknownSettlementsAreDropped() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, BlockPos.ZERO);
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(500, 64, 0));
        UUID owner = UUID.randomUUID();
        data.setAccess(a.id(), SettlementAccess.NONE.withOwner(Optional.of(owner)));
        data.setAccess(b.id(), SettlementAccess.NONE.withOwner(Optional.of(owner)));
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        var list = json.getAsJsonArray("settlement_access");
        assertEquals(2, list.size());
        var bad = new com.google.gson.JsonObject();
        bad.addProperty("settlement", "not a uuid");
        list.add(bad);
        list.add(new com.google.gson.JsonPrimitive(7));
        var ghost = list.get(0).getAsJsonObject().deepCopy();
        ghost.addProperty("settlement", UUID.randomUUID().toString());
        list.add(ghost);

        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(2, back.ownedCount(owner));
        assertEquals(Optional.of(owner), back.access(a.id()).owner());
        assertEquals(Optional.of(owner), back.access(b.id()).owner());
    }

    @Test
    void dissolvingDropsTheAccessEntry() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, BlockPos.ZERO);
        UUID owner = UUID.randomUUID();
        data.setAccess(a.id(), SettlementAccess.NONE.withOwner(Optional.of(owner)));
        assertTrue(data.removeSettlement(a.id()));
        assertEquals(0, data.ownedCount(owner));
        assertEquals(SettlementAccess.NONE, data.access(a.id()));
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        assertTrue(!json.has("settlement_access") || json.getAsJsonArray("settlement_access").isEmpty());
    }

    /** Missing test 9: a save from before settlement ownership (territories with owner_id, trust lists, no settlement_access) loads whole. */
    @Test
    void oldSaveWithTerritoriesOwnerIdAndTrustListsLoadsUnowned() {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(5, 64, -5));
        UUID player = UUID.randomUUID();
        UUID friend = UUID.randomUUID();
        Territory t = Territory.create(UUID.randomUUID(), "Gate", s.id());
        data.putTerritory(t);
        data.updateStanding(player, p -> p.withCommander(true).withTrusted(friend, true));

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        json.remove("settlement_access");
        json.getAsJsonArray("territories").forEach(e -> e.getAsJsonObject().addProperty("owner_id", player.toString()));

        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(data.settlements(), back.settlements());
        assertEquals(List.of(t), List.copyOf(back.territoriesOf(s.id())));
        assertTrue(back.standing(player).commander());
        assertTrue(back.standing(player).trusts(friend));
        assertTrue(back.access(s.id()).owner().isEmpty(), "the settlement starts unowned");
    }

    // ---- land -----------------------------------------------------------------------------------------------

    private static BlockPos inChunk(int cx, int cz) {
        return new BlockPos(cx * 16 + 8, 64, cz * 16 + 8);
    }

    @Test
    void landAndWaystoneNamesRoundTripTogether() {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        data.setGivenWaystoneName("w1", "Dorf");
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        assertTrue(json.getAsJsonObject().has("lands"));
        assertTrue(json.getAsJsonObject().has("waystone_names"));
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(data.land(s.id()), back.land(s.id()));
        assertEquals(Optional.of("Dorf"), back.givenWaystoneName("w1"));
    }

    @Test
    void registerCreatesThreeByThreeLand() {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        SettlementLand land = data.land(s.id()).orElseThrow();
        assertEquals(9, land.chunks().size());
        assertEquals(SettlementLevel.OUTPOST, land.level());
        assertFalse(land.footprintPending());
        assertTrue(data.pendingFootprints().isEmpty());
        assertEquals(s, data.settlementAt(Level.OVERWORLD, inChunk(1, -1)).orElseThrow());
        assertTrue(data.settlementAt(Level.OVERWORLD, inChunk(2, 0)).isEmpty());
        Settlement v = data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, inChunk(40, 0));
        assertTrue(data.land(v.id()).orElseThrow().footprintPending());
        assertEquals(List.of(v.id()), data.pendingFootprints());
    }

    @Test
    void secondSettlementNextToItGetsShrunkenLand() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(3, 0));
        Set<ChunkPos> chunks = data.land(b.id()).orElseThrow().chunks();
        assertEquals(6, chunks.size());
        assertFalse(chunks.contains(new ChunkPos(2, 0)), "padding of the first settlement stays free");
        assertTrue(chunks.contains(new ChunkPos(3, 0)));
        assertEquals(a, data.settlementAt(Level.OVERWORLD, inChunk(1, 0)).orElseThrow());
        assertEquals(b, data.settlementAt(Level.OVERWORLD, inChunk(3, 0)).orElseThrow());
    }

    @Test
    void removeSettlementDropsLand() {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        assertTrue(data.removeSettlement(s.id()));
        assertTrue(data.land(s.id()).isEmpty());
        assertTrue(data.settlementAt(Level.OVERWORLD, inChunk(0, 0)).isEmpty());
        assertTrue(data.chunkFree(Level.OVERWORLD, new ChunkPos(0, 0), null));
    }

    @Test
    void zoneAtTellsInsideOutskirtsAndNone() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(40, 0));
        assertEquals(Zone.INSIDE, data.zoneAt(Level.OVERWORLD, inChunk(1, 1), null));
        assertEquals(Zone.OUTSKIRTS, data.zoneAt(Level.OVERWORLD, inChunk(2, 0), null));
        assertEquals(Zone.NONE, data.zoneAt(Level.OVERWORLD, inChunk(3, 0), null));
        assertEquals(Zone.INSIDE, data.zoneAt(Level.OVERWORLD, inChunk(0, 0), a.id()));
        assertEquals(Zone.NONE, data.zoneAt(Level.OVERWORLD, inChunk(0, 0), b.id()));
        assertEquals(Zone.OUTSKIRTS, data.zoneAt(Level.OVERWORLD, inChunk(2, 0), a.id()));
        assertEquals(Zone.NONE, data.zoneAt(Level.OVERWORLD, inChunk(2, 0), b.id()));
        assertEquals(Zone.NONE, data.zoneAt(Level.NETHER, inChunk(0, 0), null));
        assertEquals(a, data.paddingSettlementAt(Level.OVERWORLD, inChunk(-2, -2)).orElseThrow());
        assertTrue(data.paddingSettlementAt(Level.OVERWORLD, inChunk(0, 0)).isEmpty());
    }

    @Test
    void landRoundTripsAndOldDataHasNone() {
        GarrisonData data = new GarrisonData();
        Settlement s = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        data.setLand(data.land(s.id()).orElseThrow().withLevel(SettlementLevel.TOWN));
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(data.land(s.id()), back.land(s.id()));
        assertEquals(s, back.settlementAt(Level.OVERWORLD, inChunk(1, 1)).orElseThrow());

        var old = json.deepCopy().getAsJsonObject();
        old.remove("lands");
        GarrisonData legacy = GarrisonData.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
        assertTrue(legacy.land(s.id()).isEmpty());
        assertTrue(legacy.settlementAt(Level.OVERWORLD, inChunk(0, 0)).isEmpty());
        assertEquals(1, legacy.settlements().size());
    }

    @Test
    void badLandEntryIsSkipped() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(40, 0));
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        var lands = json.getAsJsonArray("lands");
        lands.get(0).getAsJsonObject().addProperty("chunks", "nonsense");
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertTrue(back.land(a.id()).isEmpty());
        assertTrue(back.land(b.id()).isPresent());
    }

    @Test
    void clashOnLoadKeepsFirstRegistered() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(40, 0));
        data.setLand(new SettlementLand(b.id(), SettlementLevel.OUTPOST, Set.of(new ChunkPos(40, 0)), false));
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        // second land claims one chunk of the first
        var landB = json.getAsJsonArray("lands").get(1).getAsJsonObject();
        var arr = new com.google.gson.JsonArray();
        arr.add(new ChunkPos(40, 0).pack());
        arr.add(new ChunkPos(1, 1).pack());
        landB.add("chunks", arr);
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(a, back.settlementAt(Level.OVERWORLD, inChunk(1, 1)).orElseThrow());
        assertEquals(Set.of(new ChunkPos(40, 0)), back.land(b.id()).orElseThrow().chunks());
    }

    @Test
    void setLandOfUnknownSettlementThrows() {
        GarrisonData data = new GarrisonData();
        assertThrows(IllegalArgumentException.class,
                () -> data.setLand(new SettlementLand(UUID.randomUUID(), SettlementLevel.OUTPOST, Set.of(), false)));
    }

    @Test
    void sharedPaddingBelongsToTheNearerCentre() {
        GarrisonData data = new GarrisonData();
        Settlement first = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        data.setLand(new SettlementLand(first.id(), SettlementLevel.OUTPOST,
                Set.of(new ChunkPos(0, 0), new ChunkPos(1, 0), new ChunkPos(2, 0)), false));
        Settlement second = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(5, 0));
        assertEquals(second, data.paddingSettlementAt(Level.OVERWORLD, inChunk(3, 0)).orElseThrow());
        assertEquals(first, data.paddingSettlementAt(Level.OVERWORLD, inChunk(-1, 0)).orElseThrow());
    }

    @Test
    void registeringMergesOnlyInsideClaimedChunks() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        assertEquals(a, data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(1, 1)));
        // three chunks away: well within the old 96 block circle, but a settlement of its own with a gap between them
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(3, 0));
        assertFalse(a.id().equals(b.id()));
        assertEquals(Set.of(new ChunkPos(3, -1), new ChunkPos(3, 0), new ChunkPos(3, 1), new ChunkPos(4, -1),
                new ChunkPos(4, 0), new ChunkPos(4, 1)), data.land(b.id()).orElseThrow().chunks());
    }

    @Test
    void dissolvedMarksFollowTheStartBoxOrTheRadius() {
        GarrisonData data = new GarrisonData();
        BlockPos markA = new BlockPos(500, 64, 500);
        BlockPos markB = new BlockPos(540, 64, 500);
        data.markDissolved(Level.OVERWORLD, markA);
        data.markDissolved(Level.OVERWORLD, markB);
        // A second bell 40 blocks away: no chunk match, but the same start box holds both marks.
        var box = new net.minecraft.world.level.levelgen.structure.BoundingBox(480, 0, 480, 560, 0, 520);
        assertEquals(2, data.dissolvedMarks(Level.OVERWORLD, new BlockPos(560, 64, 510), box, 64).size());
        // Without a start: within 64 blocks finds the one, 100 blocks away finds none.
        assertEquals(List.of(markB), data.dissolvedMarks(Level.OVERWORLD, new BlockPos(590, 64, 500), null, 64));
        assertTrue(data.dissolvedMarks(Level.OVERWORLD, new BlockPos(700, 64, 500), null, 64).isEmpty());
        assertTrue(data.dissolvedMarks(Level.NETHER, markA, null, 64).isEmpty(), "other dimension");
        // removeDissolved drops exactly the marks it is given.
        data.removeDissolved(Level.OVERWORLD, List.of(markB));
        assertTrue(data.isDissolved(Level.OVERWORLD, markA));
        assertFalse(data.isDissolved(Level.OVERWORLD, markB));
    }

    @Test
    void setLandStoresWithoutTheChunksTheIndexRefused() {
        GarrisonData data = new GarrisonData();
        Settlement a = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(0, 0));
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, inChunk(10, 0));
        data.setLand(new SettlementLand(b.id(), SettlementLevel.OUTPOST,
                Set.of(new ChunkPos(10, 0), new ChunkPos(0, 0), new ChunkPos(9, 0)), false));
        Set<ChunkPos> stored = data.land(b.id()).orElseThrow().chunks();
        assertFalse(stored.contains(new ChunkPos(0, 0)), "owned by " + a.id());
        assertTrue(stored.contains(new ChunkPos(10, 0)) && stored.contains(new ChunkPos(9, 0)));
    }
}
