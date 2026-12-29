package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.*;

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
        @Override public void rename(MinecraftServer server, String id, String name) {
            if (renameFails) throw new IllegalStateException("sync");
            renames.add(id + "=" + name);
        }
    }

    @Test
    void onlyWaystonesInsideTheRadiusAndDimensionCount() {
        var nether = new WaystoneLookup.Waystone("n", Level.NETHER, CENTRE, "Hell");
        var stones = WaystonesCompat.stonesNear(List.of(at("in", 96, 0, "Edge"), at("out", 97, 0, "Out"), at("diag", 70, 70, "Diagonal"), nether),
                Level.OVERWORLD, CENTRE, 96, null);
        assertEquals(List.of("in"), stones.stream().map(WaystoneNaming.Stone::id).toList(), "boundary counts, diagonal and nether do not");
        assertTrue(WaystonesCompat.stonesNear(List.of(at("in", 1, 1, "A")), Level.OVERWORLD, CENTRE, 96, "in").isEmpty(), "the excluded one is skipped");
    }

    @Test
    void formattingIsStrippedAndLongNamesCut() {
        assertEquals("Gold Town", WaystonesCompat.clean("\u00a76Gold\u00a7r \u00a7lTown"));
        assertEquals("A B", WaystonesCompat.clean("  A\u200b \t B "));
        String cut = WaystonesCompat.clean("x".repeat(40));
        assertEquals(32, cut.length());
        assertEquals("", WaystonesCompat.clean("\u00a7a"));
    }

    @Test
    void renamesAnAutomaticWaystoneAndReportsTheGivenName() {
        Fake fake = new Fake();
        fake.stones.add(at("a", 10, 10, "\u00a7bCryaircred"));
        fake.automatic = Set.of("Cryaircred");
        Optional<String> given = new WaystonesCompat(fake).nameWaystones(null, Level.OVERWORLD, CENTRE, 96, "Hohenbrück", "");
        assertEquals(Optional.of("Hohenbrück"), given);
        assertEquals(List.of("a=Hohenbrück"), fake.renames);
    }

    @Test
    void aFailedNameLookupMeansTypedAndNothingIsRenamed() {
        Fake fake = new Fake();
        fake.stones.add(at("a", 10, 10, "Cryaircred"));
        fake.namesFail = true;
        WaystonesCompat compat = new WaystonesCompat(fake);
        assertEquals(Optional.of(""), compat.nameWaystones(null, Level.OVERWORLD, CENTRE, 96, "Hohenbrück", ""));
        assertTrue(fake.renames.isEmpty());
        assertTrue(compat.active(), "only the name lookup is lost, listing and our own names still work");
    }

    @Test
    void aFailingRenameDisablesTheCompatAndKeepsStoredState() {
        Fake fake = new Fake();
        fake.stones.add(at("a", 10, 10, "Cryaircred"));
        fake.automatic = Set.of("Cryaircred");
        fake.renameFails = true;
        WaystonesCompat compat = new WaystonesCompat(fake);
        assertEquals(Optional.empty(), compat.nameWaystones(null, Level.OVERWORLD, CENTRE, 96, "Hohenbrück", ""));
        assertFalse(compat.active());
    }

    @Test
    void aThrowingLookupDisablesTheCompat() {
        AtomicInteger calls = new AtomicInteger();
        WaystonesCompat compat = new WaystonesCompat(server -> {
            calls.incrementAndGet();
            throw new NoSuchMethodException("getAllWaystones");
        });
        assertTrue(compat.active());
        assertEquals(Optional.empty(), compat.nameWaystones(null, Level.OVERWORLD, CENTRE, 96, "Dorf", ""));
        assertFalse(compat.active());
        assertEquals(Optional.empty(), compat.nameWaystones(null, Level.OVERWORLD, CENTRE, 96, "Dorf", ""));
        assertEquals(1, calls.get(), "no further calls once disabled");

        WaystonesCompat linkage = new WaystonesCompat(server -> {
            throw new NoClassDefFoundError("net/blay09/mods/waystones/api/Waystone");
        });
        assertEquals(Optional.empty(), linkage.firstName(null, "Dorf", at("a", 0, 0, ""), 96, CENTRE));
        assertFalse(linkage.active());
    }

    @Test
    void firstNameSkipsANameAnotherWaystoneAlreadyCarries() {
        Fake fake = new Fake();
        fake.stones.add(at("new", 0, 0, ""));
        WaystonesCompat compat = new WaystonesCompat(fake);
        assertEquals(Optional.of("Dorf"), compat.firstName(null, "Dorf", at("new", 0, 0, ""), 96, CENTRE));
        fake.stones.add(at("other", 5, 5, "Dorf"));
        assertEquals(Optional.empty(), compat.firstName(null, "Dorf", at("new", 0, 0, ""), 96, CENTRE));
    }

    @Test
    void withoutTheModNothingHappens() {
        WaystonesCompat none = new WaystonesCompat(null);
        assertFalse(none.active());
        assertEquals(Optional.empty(), none.nameWaystones(null, Level.OVERWORLD, CENTRE, 96, "Dorf", ""));
        assertEquals(Optional.empty(), none.firstName(null, "Dorf", at("a", 0, 0, ""), 96, CENTRE));
    }
}
