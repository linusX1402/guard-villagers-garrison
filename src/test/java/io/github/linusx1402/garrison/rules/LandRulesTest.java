package io.github.linusx1402.garrison.rules;

import static io.github.linusx1402.garrison.rules.LandRules.LandRefusal.*;
import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.rules.LandRules.LandBatch;
import io.github.linusx1402.garrison.rules.LandRules.LandCheck;
import io.github.linusx1402.garrison.rules.LandRules.LandRefusal;
import io.github.linusx1402.garrison.rules.LandRules.LandView;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class LandRulesTest {
    private static final ChunkPos ORIGIN = new ChunkPos(0, 0);

    private static ChunkPos c(int x, int z) {
        return new ChunkPos(x, z);
    }

    private static Set<ChunkPos> set(ChunkPos... cs) {
        return new HashSet<>(java.util.List.of(cs));
    }

    private static Set<ChunkPos> row(int x0, int x1, int z) {
        Set<ChunkPos> s = new HashSet<>();
        for (int x = x0; x <= x1; x++) s.add(c(x, z));
        return s;
    }

    private static final class View implements LandView {
        Set<ChunkPos> chunks;
        int max;
        Predicate<ChunkPos> free = x -> true;
        Map<ChunkPos, String> blockers = new HashMap<>();
        Set<ChunkPos> desks = new HashSet<>();
        ChunkPos centre = ORIGIN;

        View(int max, Set<ChunkPos> chunks) {
            this.max = max;
            this.chunks = chunks;
        }

        public Set<ChunkPos> chunks() {
            return chunks;
        }

        public ChunkPos centre() {
            return centre;
        }

        public int maxChunks() {
            return max;
        }

        public boolean freeFor(ChunkPos x) {
            return free.test(x);
        }

        public Optional<String> blockerIn(ChunkPos x) {
            return Optional.ofNullable(blockers.get(x));
        }

        public boolean deskIn(ChunkPos x) {
            return desks.contains(x);
        }
    }

    private static View home() {
        return new View(16, LandGeometry.square(ORIGIN, 1));
    }

    private static LandCheck claim(View v, ChunkPos... cs) {
        return LandRules.check(v, new LandBatch(set(cs), Set.of()), ORIGIN);
    }

    private static LandCheck release(View v, ChunkPos... cs) {
        return LandRules.check(v, new LandBatch(Set.of(), set(cs)), ORIGIN);
    }

    private static void assertRefused(LandRefusal expected, LandCheck r) {
        assertEquals(Optional.of(expected), r.refusal());
    }

    @Test
    void validClaimAndRelease() {
        assertTrue(claim(home(), c(2, 0)).ok());
        assertTrue(release(home(), c(1, 1)).ok());
    }

    @Test
    void emptyBatch() {
        assertRefused(EMPTY, LandRules.check(home(), new LandBatch(Set.of(), Set.of()), ORIGIN));
    }

    @Test
    void onlyNoOpsIsEmpty() {
        assertRefused(EMPTY, claim(home(), c(1, 0)));
        assertRefused(EMPTY, release(home(), c(5, 5)));
    }

    @Test
    void noOpsAreIgnoredAlongsideRealChanges() {
        View v = home();
        assertTrue(LandRules.check(v, new LandBatch(set(c(1, 0), c(2, 0)), set(c(5, 5))), ORIGIN).ok());
    }

    @Test
    void tooBig() {
        Set<ChunkPos> big = row(0, 64, 5);
        assertEquals(65, big.size());
        assertRefused(TOO_BIG, LandRules.check(home(), new LandBatch(big, Set.of()), ORIGIN));
    }

    @Test
    void exactlyBatchLimitIsNotTooBig() {
        View v = new View(500, LandGeometry.square(ORIGIN, 1));
        Set<ChunkPos> b = row(2, 33, 0);
        b.addAll(row(2, 33, 1));
        assertEquals(64, b.size());
        assertTrue(LandRules.check(v, new LandBatch(b, Set.of()), c(15, 0)).ok());
    }

    @Test
    void tooFar() {
        View v = home();
        assertRefused(TOO_FAR, claim(v, c(33, 0)));
        assertRefused(TOO_FAR, LandRules.check(v, new LandBatch(Set.of(), set(c(0, -33))), ORIGIN));
        View far = new View(16, set(c(40, 0)));
        far.centre = c(40, 0);
        assertRefused(TOO_FAR, release(far, c(40, 0)));
    }

    @Test
    void thirtyTwoAwayIsReachable() {
        View v = new View(50, row(0, 32, 0));
        assertTrue(claim(v, c(32, 1)).ok());
    }

    @Test
    void overlap() {
        assertRefused(OVERLAP, LandRules.check(home(), new LandBatch(set(c(1, 0)), set(c(1, 0))), ORIGIN));
    }

    @Test
    void taken() {
        View v = home();
        v.free = x -> !x.equals(c(2, 0));
        assertRefused(TAKEN, claim(v, c(2, 0)));
    }

    @Test
    void centre() {
        assertRefused(CENTRE, release(home(), ORIGIN));
    }

    @Test
    void desk() {
        View v = home();
        v.desks.add(c(1, 0));
        assertRefused(DESK, release(v, c(1, 0)));
    }

    @Test
    void blockedCarriesName() {
        View v = home();
        v.blockers.put(c(0, 1), "Barracks");
        LandCheck r = release(v, c(0, 1));
        assertRefused(BLOCKED, r);
        assertEquals("Barracks", r.detail());
    }

    @Test
    void blockedPicksFirstChunkInSortedOrder() {
        View v = home();
        v.blockers.put(c(1, 1), "B");
        v.blockers.put(c(-1, 1), "A");
        assertEquals("A", release(v, c(1, 1), c(-1, 1)).detail());
    }

    @Test
    void centreBeatsDeskBeatsBlocked() {
        View v = home();
        v.desks.add(c(1, 0));
        v.blockers.put(c(1, 1), "X");
        assertRefused(DESK, release(v, c(1, 1), c(1, 0)));
        assertRefused(CENTRE, release(v, c(1, 1), c(1, 0), ORIGIN));
    }

    @Test
    void takenBeatsBlockedAndOverlapBeatsTaken() {
        View v = home();
        v.free = x -> false;
        v.blockers.put(c(1, 1), "X");
        assertRefused(TAKEN, LandRules.check(v, new LandBatch(set(c(2, 0)), set(c(1, 1))), ORIGIN));
        assertRefused(OVERLAP, LandRules.check(v, new LandBatch(set(c(2, 0)), set(c(2, 0))), ORIGIN));
    }

    @Test
    void releaseSplittingLandIsNotConnected() {
        View v = new View(16, row(-2, 2, 0));
        assertRefused(NOT_CONNECTED, release(v, c(1, 0)));
        assertTrue(release(v, c(2, 0)).ok());
    }

    @Test
    void diagonalClaimIsNotConnected() {
        assertRefused(NOT_CONNECTED, claim(home(), c(2, 2)));
    }

    @Test
    void claimNotTouchingLandIsNotConnected() {
        assertRefused(NOT_CONNECTED, claim(home(), c(5, 0)));
    }

    @Test
    void mixedBatchValidOnlyAsWhole() {
        // plus-shaped land, release the arm (1,0) and claim (2,1) which would need (1,1) too
        View v = new View(16, set(c(0, 0), c(1, 0), c(0, 1), c(1, 1), c(2, 0)));
        // release (1,0) alone splits (2,0) off
        assertRefused(NOT_CONNECTED, release(v, c(1, 0)));
        // claiming (2,1) alone is fine
        assertTrue(claim(v, c(2, 1)).ok());
        // release (1,0) and claim (2,1): (2,0) reconnects through (2,1)-(1,1)
        assertTrue(LandRules.check(v, new LandBatch(set(c(2, 1)), set(c(1, 0))), ORIGIN).ok());
        // but release plus a claim that does not reconnect is refused
        assertRefused(NOT_CONNECTED, LandRules.check(v, new LandBatch(set(c(3, 0)), set(c(1, 0))), ORIGIN));
    }

    @Test
    void growToLimitAndOver() {
        View v = new View(10, row(0, 8, 0));
        assertTrue(claim(v, c(9, 0)).ok());
        View full = new View(10, row(0, 9, 0));
        assertRefused(TOO_MANY, claim(full, c(10, 0)));
    }

    @Test
    void overLimitMayReleaseSwapButNotGrow() {
        View v = new View(5, row(0, 7, 0)); // 8 chunks, limit 5
        assertTrue(release(v, c(7, 0)).ok());
        assertTrue(LandRules.check(v, new LandBatch(set(c(6, 1)), set(c(7, 0))), ORIGIN).ok());
        assertRefused(TOO_MANY, claim(v, c(8, 0)));
        assertRefused(TOO_MANY, claim(v, c(7, 1)));
    }

    @Test
    void landlessFirstClaimNeedsOnlyConnectedBatch() {
        View v = new View(16, Set.of());
        // does not include the centre
        assertTrue(claim(v, c(3, 3), c(4, 3), c(3, 4)).ok());
        assertRefused(NOT_CONNECTED, claim(v, c(3, 3), c(5, 5)));
        assertRefused(NOT_CONNECTED, claim(v, c(3, 3), c(4, 4)));
    }

    @Test
    void landlessClaimStillObeysLimit() {
        View v = new View(2, Set.of());
        assertRefused(TOO_MANY, claim(v, c(1, 0), c(2, 0), c(3, 0)));
    }
}
