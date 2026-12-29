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
        assertEquals(Kind.FREE, s.kind(new ChunkPos(3, 3)));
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
        assertTrue(s.toggle(new ChunkPos(1 + Limits.LAND_BATCH_REACH, 0)));
        assertFalse(s.toggle(new ChunkPos(2 + Limits.LAND_BATCH_REACH, 0)));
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
        assertEquals(Paint.CLAIM, sel().begin(new ChunkPos(3, 3)).orElseThrow());
        var m = sel();
        m.toggle(new ChunkPos(3, 3));
        assertEquals(Paint.CLEAR, m.begin(new ChunkPos(3, 3)).orElseThrow());
    }

    @Test
    void fastMouseLeavesNoGap() {
        var s = sel();
        s.paintLine(Paint.CLAIM, new ChunkPos(3, 3), new ChunkPos(9, 6));
        // every step of the longer axis has a chunk, consecutive chunks touch
        var marks = new HashSet<>(s.claimMarks());
        assertEquals(7, marks.size());
        for (int x = 3; x <= 9; x++) {
            final int fx = x;
            assertTrue(marks.stream().anyMatch(c -> c.x() == fx), "column " + x);
        }
        assertTrue(marks.contains(new ChunkPos(3, 3)) && marks.contains(new ChunkPos(9, 6)));
    }

    @Test
    void batchStopsAtLimit() {
        var s = sel(Set.of(), 5000, true);
        s.paintLine(Paint.CLAIM, new ChunkPos(2, -32), new ChunkPos(2, 32));
        assertEquals(Limits.LAND_BATCH, s.markCount());
        assertTrue(s.full());
        assertFalse(s.toggle(new ChunkPos(3, 0)));
        // unmarking still works at the limit
        assertTrue(s.paint(Paint.CLEAR, s.claimMarks().iterator().next()));
        assertFalse(s.full());
    }

    @Test
    void verdictMirrorsTheRules() {
        var s = sel();
        assertEquals(Optional.empty(), s.refusalKey());
        assertFalse(s.canApply());
        s.toggle(new ChunkPos(5, 5)); // not touching the land
        assertEquals(LandRefusal.NOT_CONNECTED, s.check().refusal().orElseThrow());
        assertEquals(Optional.of("message.guardvillagersgarrison.land.not_connected"), s.refusalKey());
        s.reset();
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
        var claimTaken = new ChunkPos(5, 0);
        var releaseOk = new ChunkPos(-1, -1);
        var releaseNowBlocked = new ChunkPos(1, 1);
        old.toggle(claimOk);
        old.toggle(claimTaken);
        old.toggle(releaseOk);
        old.toggle(releaseNowBlocked);
        assertEquals(4, old.markCount());
        // After the refresh: another settlement owns (5,0), and an area lies in (1,1).
        var fresh = new LandSelection(LandGeometry.square(C, 1), C, new ChunkPos(1, 0),
                Set.of(new ChunkPos(0, 1), releaseNowBlocked), Set.of(claimTaken), 20, true);
        fresh.carryOver(old);
        assertEquals(Mark.CLAIM, fresh.mark(claimOk));
        assertEquals(Mark.RELEASE, fresh.mark(releaseOk));
        assertEquals(Mark.NONE, fresh.mark(claimTaken));
        assertEquals(Mark.NONE, fresh.mark(releaseNowBlocked));
        assertEquals(2, fresh.markCount());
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
        for (int i = 0; i < Limits.LAND_BATCH; i++) assertTrue(old.toggle(new ChunkPos(2 + i % 8, 2 + i / 8)));
        var fresh = sel(Set.of(), 500, true);
        fresh.carryOver(old);
        assertEquals(Limits.LAND_BATCH, fresh.markCount());
        assertTrue(fresh.full());
    }
}
