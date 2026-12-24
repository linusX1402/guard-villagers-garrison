package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class WaystonesCompatTest {
    private static final BlockPos CENTRE = new BlockPos(100, 64, 100);

    private static WaystoneLookup.Waystone at(int dx, int dz, String name) {
        return new WaystoneLookup.Waystone(Level.OVERWORLD, CENTRE.offset(dx, 30, dz), name);
    }

    @Test
    void nearestInsideTheRadiusWins() {
        WaystonesCompat compat = new WaystonesCompat(server -> List.of(at(50, 0, "Far"), at(10, 10, "Near"), at(96, 0, "Edge")));
        assertEquals(Optional.of("Near"), compat.nameNear(null, Level.OVERWORLD, CENTRE, 96));
        assertEquals(Optional.of("Edge"), WaystonesCompat.nearest(List.of(at(96, 0, "Edge")), Level.OVERWORLD, CENTRE, 96), "boundary counts");
    }

    @Test
    void outsideTheRadiusOrOtherDimensionIsIgnored() {
        var nether = new WaystoneLookup.Waystone(Level.NETHER, CENTRE, "Hell");
        assertEquals(Optional.empty(), WaystonesCompat.nearest(List.of(at(97, 0, "Out"), nether), Level.OVERWORLD, CENTRE, 96));
        assertEquals(Optional.empty(), WaystonesCompat.nearest(List.of(at(70, 70, "Diagonal")), Level.OVERWORLD, CENTRE, 96));
        assertEquals(Optional.of("In"), WaystonesCompat.nearest(List.of(nether, at(0, 90, "In")), Level.OVERWORLD, CENTRE, 96));
    }

    @Test
    void formattingIsStrippedAndLongNamesCut() {
        assertEquals("Gold Town", WaystonesCompat.clean("\u00a76Gold\u00a7r \u00a7lTown"));
        assertEquals("A B", WaystonesCompat.clean("  A\u200b \t B "));
        String cut = WaystonesCompat.clean("x".repeat(40));
        assertEquals(32, cut.length());
        assertEquals("", WaystonesCompat.clean("\u00a7a"));
        assertEquals(Optional.empty(), WaystonesCompat.nearest(List.of(at(1, 1, "\u00a7c")), Level.OVERWORLD, CENTRE, 96), "empty name = no waystone");
        assertEquals(Optional.of("Weißenfels"), WaystonesCompat.nearest(List.of(at(1, 1, "\u00a7cWeißenfels")), Level.OVERWORLD, CENTRE, 96));
    }

    @Test
    void aThrowingLookupDisablesTheCompat() {
        AtomicInteger calls = new AtomicInteger();
        WaystonesCompat compat = new WaystonesCompat(server -> {
            calls.incrementAndGet();
            throw new NoSuchMethodException("getAllWaystones");
        });
        assertTrue(compat.active());
        assertEquals(Optional.empty(), compat.nameNear(null, Level.OVERWORLD, CENTRE, 96));
        assertFalse(compat.active());
        assertEquals(Optional.empty(), compat.nameNear(null, Level.OVERWORLD, CENTRE, 96));
        assertEquals(1, calls.get(), "no further calls once disabled");

        WaystonesCompat linkage = new WaystonesCompat(server -> {
            throw new NoClassDefFoundError("net/blay09/mods/waystones/api/Waystone");
        });
        assertEquals(Optional.empty(), linkage.nameNear(null, Level.OVERWORLD, CENTRE, 96));
        assertFalse(linkage.active());
    }

    @Test
    void withoutTheModNothingHappens() {
        WaystonesCompat none = new WaystonesCompat(null);
        assertFalse(none.active());
        assertEquals(Optional.empty(), none.nameNear(null, Level.OVERWORLD, CENTRE, 96));
    }
}
