package io.github.linusx1402.garrison.client.screen.map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.screen.map.LandSelection.Kind;
import io.github.linusx1402.garrison.client.screen.map.LandSelection.Lock;
import io.github.linusx1402.garrison.client.screen.map.LandSelection.Mark;
import io.github.linusx1402.garrison.client.screen.map.LandSelection.Paint;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.rules.LandRules.LandRefusal;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import net.minecraft.world.level.ChunkPos;

class LandSelectionTest {
    private static final ChunkPos C = new ChunkPos(0, 0);

    private static LandSelection sel(Set<ChunkPos> neighbours, int max, boolean editable) {
        return new LandSelection(LandGeometry.square(C, 1), C, new ChunkPos(1, 0), Set.of(new ChunkPos(0, 1)), neighbours, max, editable);
    }

    private static LandSelection sel() {
        return sel(Set.of(), 20, true);
    }

    @Test
    void kinds() {
        var s = sel(Set.of(new ChunkPos(10, 0)), 20, true);
        assertEquals(Kind.OWN, s.kind(C));
        assertEquals(Kind.FREE, s.kind(new ChunkPos(2, 1)));
        assertEquals(Kind.NEIGHBOUR, s.kind(new ChunkPos(10, 0)));
        assertEquals(Kind.NEIGHBOUR_PADDING, s.kind(new ChunkPos(9, 1)));
        assertEquals(Lock.CENTRE, s.lock(C));
        assertEquals(Lock.DESK, s.lock(new ChunkPos(1, 0)));
        assertEquals(Lock.BLOCKED, s.lock(new ChunkPos(0, 1)));
        assertEquals(Lock.NONE, s.lock(new ChunkPos(-1, -1)));
    }

    @Test
    void clickClaimsReleasesAndUnmarks() {
        var s = sel();
        var out = new ChunkPos(2, 0);
        assertTrue(s.toggle(out));
        assertEquals(Mark.CLAIM, s.mark(out));
        assertTrue(s.toggle(out));
        assertEquals(Mark.NONE, s.mark(out));
        var in = new ChunkPos(-1, -1);
        assertTrue(s.toggle(in));
        assertEquals(Mark.RELEASE, s.mark(in));
        assertEquals(8, s.usedAfter());
    }

    @Test
    void lockedAndTakenChunksCannotBeMarked() {
        var s = sel(Set.of(new ChunkPos(10, 0)), 20, true);
        assertFalse(s.toggle(C));
        assertFalse(s.toggle(new ChunkPos(1, 0)));
        assertFalse(s.toggle(new ChunkPos(0, 1)));
        assertFalse(s.toggle(new ChunkPos(10, 0)));
        assertFalse(s.toggle(new ChunkPos(9, 0)));
        assertFalse(s.hasChanges());
    }

    @Test
    void reachFromDeskLimitsClaims() {
        var s = sel();
        s.paintLine(Paint.CLAIM, new ChunkPos(2, 0), new ChunkPos(Limits.LAND_BATCH_REACH + 5, 0));
        assertEquals(Mark.CLAIM, s.mark(new ChunkPos(1 + Limits.LAND_BATCH_REACH, 0)));
        assertEquals(Mark.NONE, s.mark(new ChunkPos(2 + Limits.LAND_BATCH_REACH, 0)));
    }

    @Test
    void dragPaintsWithStateOfFirstChunk() {
        var s = sel();
        var p = s.begin(new ChunkPos(-1, -1)).orElseThrow();
        assertEquals(Paint.RELEASE, p);
        // the line leaves the land after its first chunk: the free chunks it passes stay unmarked
        s.paintLine(p, new ChunkPos(-1, -1), new ChunkPos(-1, -4));
        assertEquals(Set.of(new ChunkPos(-1, -1)), s.releaseMarks());
        assertTrue(s.claimMarks().isEmpty());
        assertEquals(Paint.CLAIM, sel().begin(new ChunkPos(2, 1)).orElseThrow());
        var m = sel();
        m.toggle(new ChunkPos(2, 1));
        assertEquals(Paint.CLEAR, m.begin(new ChunkPos(2, 1)).orElseThrow());
    }

    @Test
    void fastMouseLeavesNoGap() {
        var s = sel();
        s.paintLine(Paint.CLAIM, new ChunkPos(2, 0), new ChunkPos(8, 3));
        // every step of the longer axis has a chunk, consecutive chunks touch
        var marks = new HashSet<>(s.claimMarks());
        for (int x = 2; x <= 8; x++) {
            final int fx = x;
            assertTrue(marks.stream().anyMatch(c -> c.x() == fx), "column " + x);
        }
        assertTrue(marks.contains(new ChunkPos(2, 0)) && marks.contains(new ChunkPos(8, 3)));
    }

    @Test
    void batchStopsAtLimit() {
        var s = sel(Set.of(), 5000, true);
        for (int x = 2; x <= 4; x++) s.paintLine(Paint.CLAIM, new ChunkPos(x, 0), new ChunkPos(x, 30));
        assertEquals(Limits.LAND_BATCH, s.markCount());
        assertTrue(s.full());
        assertFalse(s.toggle(new ChunkPos(5, 0)));
        // unmarking still works at the limit
        assertTrue(s.paint(Paint.CLEAR, s.claimMarks().iterator().next()));
        assertFalse(s.full());
    }

    @Test
    void verdictMirrorsTheRules() {
        var s = sel();
        assertEquals(Optional.empty(), s.refusalKey());
        assertFalse(s.canApply());
        s.toggle(new ChunkPos(2, 0));
        assertTrue(s.canApply());
        s.toggle(new ChunkPos(-1, 0)); // release the west side: still one piece
        assertTrue(s.canApply());
    }

    @Test
    void limitAndSplit() {
        var full = sel(Set.of(), 9, true);
        full.toggle(new ChunkPos(2, 0));
        assertTrue(full.overLimitAfter());
        assertEquals(LandRefusal.TOO_MANY, full.check().refusal().orElseThrow());
        full.toggle(new ChunkPos(-1, -1));
        assertEquals(9, full.usedAfter());
        assertTrue(full.canApply());
        var split = sel();
        split.toggle(new ChunkPos(0, -1)); // releasing the middle of the top row keeps a ring
        assertTrue(split.canApply());
    }

    @Test
    void readOnlyViewerCannotMark() {
        var s = sel(Set.of(), 20, false);
        assertTrue(s.begin(new ChunkPos(2, 0)).isEmpty());
        assertFalse(s.toggle(new ChunkPos(2, 0)));
        assertFalse(s.canApply());
    }

    @Test
    void carryOverKeepsLegalMarksAndDropsTheRest() {
        var old = sel();
        var claimOk = new ChunkPos(2, 0);
        var claimTaken = new ChunkPos(4, 0);
        var releaseOk = new ChunkPos(-1, -1);
        var releaseNowBlocked = new ChunkPos(1, 1);
        old.toggle(claimOk);
        old.toggle(new ChunkPos(3, 0));
        old.toggle(claimTaken);
        old.toggle(releaseOk);
        old.toggle(releaseNowBlocked);
        assertEquals(5, old.markCount());
        // After the refresh: another settlement owns (5,0), and an area lies in (1,1).
        var fresh = new LandSelection(LandGeometry.square(C, 1), C, new ChunkPos(1, 0),
                Set.of(new ChunkPos(0, 1), releaseNowBlocked), Set.of(claimTaken), 20, true);
        fresh.carryOver(old);
        assertEquals(Mark.CLAIM, fresh.mark(claimOk));
        assertEquals(Mark.RELEASE, fresh.mark(releaseOk));
        assertEquals(Mark.NONE, fresh.mark(claimTaken));
        assertEquals(Mark.NONE, fresh.mark(releaseNowBlocked));
        assertEquals(2, fresh.markCount()); // (2,0) and the release; (3,0) is now padding of the neighbour
    }

    @Test
    void carryOverDropsAClaimThatBecameOwn() {
        var old = sel();
        old.toggle(new ChunkPos(2, 0));
        var fresh = new LandSelection(LandGeometry.square(C, 2), C, new ChunkPos(1, 0), Set.of(), Set.of(), 20, true);
        fresh.carryOver(old);
        assertFalse(fresh.hasChanges());
    }

    @Test
    void carryOverIntoReadOnlySelectionMarksNothing() {
        var old = sel();
        old.toggle(new ChunkPos(2, 0));
        var readOnly = sel(Set.of(), 20, false);
        readOnly.carryOver(old);
        assertFalse(readOnly.hasChanges());
    }

    @Test
    void carryOverStopsAtTheBatchLimit() {
        var old = sel(Set.of(), 500, true);
        for (int i = 0; i < Limits.LAND_BATCH; i++) assertTrue(old.toggle(new ChunkPos(2 + i % 8, i / 8)));
        var fresh = sel(Set.of(), 500, true);
        fresh.carryOver(old);
        assertEquals(Limits.LAND_BATCH, fresh.markCount());
        assertTrue(fresh.full());
    }

    @Test
    void onlyChunksNextToLandOrMarksAreClaimable() {
        var s = sel();
        assertFalse(s.claimable(new ChunkPos(3, 0)));
        assertFalse(s.claimable(new ChunkPos(2, 2))); // diagonal only
        assertTrue(s.toggle(new ChunkPos(2, 0)));
        assertTrue(s.claimable(new ChunkPos(3, 0)));
        // releasing the chunk the claim hangs on, with nothing else touching it, drops the claim
        var t = sel();
        t.toggle(new ChunkPos(2, 1));
        t.toggle(new ChunkPos(1, 1));
        assertEquals(Mark.NONE, t.mark(new ChunkPos(2, 1)));
    }

    @Test
    void emptyLandAllowsOnlyTheCentre() {
        var s = new LandSelection(Set.of(), C, C, Set.of(), Set.of(), 20, true);
        assertFalse(s.claimable(new ChunkPos(1, 0)));
        assertTrue(s.claimable(C));
        s.toggle(C);
        assertTrue(s.claimable(new ChunkPos(1, 0)));
    }

    @Test
    void removingAMarkDropsClaimsThatLoseTheirConnection() {
        var s = sel();
        s.paintLine(Paint.CLAIM, new ChunkPos(2, 0), new ChunkPos(5, 0));
        assertEquals(4, s.markCount());
        s.paint(Paint.CLEAR, new ChunkPos(3, 0));
        assertEquals(Set.of(new ChunkPos(2, 0)), s.claimMarks());
    }

    @Test
    void carryOverDoesNotDependOnOrder() {
        var old = sel();
        old.paintLine(Paint.CLAIM, new ChunkPos(2, 0), new ChunkPos(4, 0));
        var reversed = new LandSelection(LandGeometry.square(C, 1), C, new ChunkPos(1, 0), Set.of(new ChunkPos(0, 1)), Set.of(), 20, true);
        // a selection whose claim set iterates far end first
        reversed.carryOver(old);
        assertEquals(3, reversed.markCount());
    }

    @Test
    void leavingAndReenteringTheMapPaintsNoLineBetween() {
        var s = sel();
        s.paint(Paint.CLAIM, new ChunkPos(2, 0));
        // the mouse leaves; coming back at (2,1) paints only that chunk, not the way between
        s.paint(Paint.CLAIM, new ChunkPos(2, 1));
        assertEquals(Set.of(new ChunkPos(2, 0), new ChunkPos(2, 1)), s.claimMarks());
    }
}
