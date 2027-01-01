package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class WaystonesCompatTest {
    private static final BlockPos CENTRE = new BlockPos(100, 64, 100);

    private static WaystoneLookup.Waystone at(String id, int dx, int dz, String name) {
        return new WaystoneLookup.Waystone(id, Level.OVERWORLD, CENTRE.offset(dx, 30, dz), name);
    }

    /** A fake Waystones: a list, the generated names, and a record of renames. */
    private static final class Fake implements WaystoneLookup {
        final List<Waystone> stones = new ArrayList<>();
        final List<String> renames = new ArrayList<>();
        Set<String> automatic = Set.of();
        boolean namesFail;
        boolean renameFails;

        @Override public List<Waystone> all(MinecraftServer server) { return stones; }
        @Override public Set<String> automaticNames(MinecraftServer server) {
            if (namesFail) throw new NoSuchMethodError("getUsedNames");
            return automatic;
        }
        @Override public boolean rename(MinecraftServer server, String id, String name) {
            if (renameFails) throw new IllegalStateException("sync");
            renames.add(id + "=" + name);
            stones.replaceAll(w -> w.id().equals(id) ? new Waystone(id, w.dimension(), w.pos(), name) : w);
            return true;
        }
    }

    @Test
    void onlyWaystonesPassingTheAreaTestAndInTheDimensionCount() {
        var nether = new WaystoneLookup.Waystone("n", Level.NETHER, CENTRE, "Hell");
        var stones = WaystonesCompat.stonesNear(List.of(at("in", 20, 0, "Inside"), at("out", 60, 0, "Out"), nether),
                Level.OVERWORLD, CENTRE, null, w -> w.pos().getX() < CENTRE.getX() + 40);
        assertEquals(List.of("in"), stones.stream().map(WaystoneNaming.Stone::id).toList(), "the filter decides, the nether never counts");
        assertTrue(WaystonesCompat.stonesNear(List.of(at("in", 1, 1, "A")), Level.OVERWORLD, CENTRE, "in", w -> true).isEmpty(), "the excluded one is skipped");
    }
    @Test
    void formattingIsStrippedAndLongNamesCut() {
        assertEquals("Gold Town", WaystonesCompat.clean("\u00a76Gold\u00a7r \u00a7lTown"));
        assertEquals("A B", WaystonesCompat.clean("  A\u200b \t B "));
        String cut = WaystonesCompat.clean("x".repeat(40));
        assertEquals(32, cut.length());
        assertEquals("", WaystonesCompat.clean("\u00a7a"));
    }

    private static Settlement found(GarrisonData data, BlockPos centre) {
        return data.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, centre);
    }

    @Test
    void renamesAnAutomaticWaystoneAndRemembersTheName() {
        Fake fake = new Fake();
        fake.stones.add(at("a", 10, 10, "Cryaircred"));
        fake.automatic = Set.of("Cryaircred");
        GarrisonData data = new GarrisonData();
        Settlement s = found(data, CENTRE);
        var done = new WaystonesCompat(fake).nameWaystones(null, data, s, "Hohenbrück");
        assertEquals(Optional.of(new WaystoneNaming.Rename("a", "Hohenbrück")), done);
        assertEquals(List.of("a=Hohenbrück"), fake.renames);
        assertEquals(Optional.of("Hohenbrück"), data.givenWaystoneName("a"));
    }

    @Test
    void aNameTypedBackIsKeptAcrossRefreshes() {
        Fake fake = new Fake();
        fake.stones.add(at("a", 10, 10, "Cryaircred"));
        fake.automatic = Set.of("Cryaircred");
        GarrisonData data = new GarrisonData();
        Settlement s = found(data, CENTRE);
        WaystonesCompat compat = new WaystonesCompat(fake);
        compat.nameWaystones(null, data, s, "Dorf");
        // the player types the old generated name back; it is still in usedNames
        fake.stones.set(0, at("a", 10, 10, "Cryaircred"));
        compat.nameWaystones(null, data, s, "Dorf");
        compat.nameWaystones(null, data, s, "Dorf");
        assertEquals(List.of("a=Dorf"), fake.renames, "only the first rename");
        assertEquals(Optional.of("Dorf"), data.givenWaystoneName("a"), "the entry stays");
    }

    @Test
    void aFailedNameLookupMeansTypedAndNothingIsRenamed() {
        Fake fake = new Fake();
        fake.stones.add(at("a", 10, 10, "Cryaircred"));
        fake.namesFail = true;
        WaystonesCompat compat = new WaystonesCompat(fake);
        GarrisonData data = new GarrisonData();
        assertEquals(Optional.empty(), compat.nameWaystones(null, data, found(data, CENTRE), "Hohenbrück"));
        assertTrue(fake.renames.isEmpty());
        assertTrue(compat.active(), "only the name lookup is lost, listing and our own names still work");
    }

    @Test
    void aFailingRenameDisablesTheCompatAndRemembersNothing() {
        Fake fake = new Fake();
        fake.stones.add(at("a", 10, 10, "Cryaircred"));
        fake.automatic = Set.of("Cryaircred");
        fake.renameFails = true;
        WaystonesCompat compat = new WaystonesCompat(fake);
        GarrisonData data = new GarrisonData();
        assertEquals(Optional.empty(), compat.nameWaystones(null, data, found(data, CENTRE), "Hohenbrück"));
        assertFalse(compat.active());
        assertEquals(Optional.empty(), data.givenWaystoneName("a"));
    }

    @Test
    void aThrowingLookupDisablesTheCompat() {
        AtomicInteger calls = new AtomicInteger();
        WaystonesCompat compat = new WaystonesCompat(server -> {
            calls.incrementAndGet();
            throw new NoSuchMethodException("getAllWaystones");
        });
        GarrisonData data = new GarrisonData();
        Settlement s = found(data, CENTRE);
        assertTrue(compat.active());
        assertEquals(Optional.empty(), compat.nameWaystones(null, data, s, "Dorf"));
        assertFalse(compat.active());
        assertEquals(Optional.empty(), compat.nameWaystones(null, data, s, "Dorf"));
        assertEquals(1, calls.get(), "no further calls once disabled");

        WaystonesCompat linkage = new WaystonesCompat(server -> {
            throw new NoClassDefFoundError("net/blay09/mods/waystones/api/Waystone");
        });
        assertEquals(Optional.empty(), linkage.firstName(null, data, s, "Dorf", at("a", 0, 0, "")));
        assertFalse(linkage.active());
    }

    @Test
    void theLoggedCauseIsTheOneInsideWaystones() {
        var wrapped = new java.lang.reflect.InvocationTargetException(new IllegalStateException("boom"));
        assertEquals("java.lang.IllegalStateException: boom", WaystonesCompat.describe(wrapped));
    }

    @Test
    void firstNameSkipsANameAnotherWaystoneAlreadyCarries() {
        Fake fake = new Fake();
        fake.stones.add(at("new", 0, 0, ""));
        WaystonesCompat compat = new WaystonesCompat(fake);
        GarrisonData data = new GarrisonData();
        Settlement s = found(data, CENTRE);
        assertEquals(Optional.of("Dorf"), compat.firstName(null, data, s, "Dorf", at("new", 0, 0, "")));
        fake.stones.add(at("other", 5, 5, "Dorf"));
        assertEquals(Optional.empty(), compat.firstName(null, data, s, "Dorf", at("new", 0, 0, "")));
    }

    /** Two settlements side by side: a waystone belongs to the one whose claimed chunk it stands in; the padding is nobody's. */
    @Test
    void waystonesBelongToTheSettlementWhoseChunkTheyStandIn() {
        GarrisonData data = new GarrisonData();
        Settlement a = found(data, CENTRE); // chunks 5..7 (blocks 80..127)
        Settlement b = data.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, CENTRE.offset(64, 0, 0)); // chunks 9..11
        assertNotEquals(a.id(), b.id());
        Fake fake = new Fake();
        fake.stones.add(at("mid", 50, 0, "Cryaircred")); // chunk 9: B's
        fake.stones.add(at("pad", 30, 0, "Padding"));    // chunk 8: padding of both
        fake.automatic = Set.of("Cryaircred", "Padding");
        WaystonesCompat compat = new WaystonesCompat(fake);
        assertEquals(Optional.empty(), compat.nameWaystones(null, data, a, "A-Dorf"), "in B's chunk, or in the padding: not A's");
        assertEquals(Optional.of(new WaystoneNaming.Rename("mid", "B-Burg")), compat.nameWaystones(null, data, b, "B-Burg"));
        // a neighbour's waystone does not count as "already carries the name" in the first-name path
        fake.stones.add(at("new", 0, 0, ""));
        assertEquals(Optional.of("B-Burg"), compat.firstName(null, data, a, "B-Burg", at("new", 0, 0, "")), "the one named B-Burg is B's");
        fake.stones.add(at("mine", 5, 0, "A-Dorf"));
        assertEquals(Optional.empty(), compat.firstName(null, data, a, "A-Dorf", at("new", 0, 0, "")), "A's own waystone does");
    }

    @Test
    void aWaystoneInThePaddingOrASettlementWithoutLandNamesNothing() {
        GarrisonData data = new GarrisonData();
        Settlement a = found(data, CENTRE);
        Fake fake = new Fake();
        fake.stones.add(at("pad", 30, 0, "Cryaircred")); // chunk 8: padding
        fake.automatic = Set.of("Cryaircred");
        WaystonesCompat compat = new WaystonesCompat(fake);
        assertEquals(Optional.empty(), compat.nameWaystones(null, data, a, "Dorf"), "padding does not count");
        fake.stones.set(0, at("edge", 27, 0, "Cryaircred")); // block x 127, last block of chunk 7
        assertEquals(Optional.of(new WaystoneNaming.Rename("edge", "Dorf")), compat.nameWaystones(null, data, a, "Dorf"), "a chunk edge uses the block position");
        data.removeLand(a.id());
        fake.stones.set(0, at("edge", 27, 0, "Cryaircred"));
        assertEquals(Optional.empty(), compat.nameWaystones(null, data, a, "Dorf"), "no land, no waystone name");
    }

    @Test
    void withoutTheModNothingHappens() {
        WaystonesCompat none = new WaystonesCompat(null);
        assertFalse(none.active());
        assertEquals(Optional.empty(), none.nameWaystones(null, new GarrisonData(), found(new GarrisonData(), CENTRE), "Dorf"));
        assertEquals(Optional.empty(), none.firstName(null, new GarrisonData(), found(new GarrisonData(), CENTRE), "Dorf", at("a", 0, 0, "")));
    }
}
