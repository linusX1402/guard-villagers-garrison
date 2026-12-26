package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.RectArea;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MountedDutyCheckSamplingTest {
    @Test
    void smallChecksAreScannedFully() {
        assertEquals(1, MountedDutyCheck.sampleStep(1));
        assertEquals(1, MountedDutyCheck.sampleStep(MountedDutyCheck.MAX_SAMPLED_COLUMNS));
    }

    @Test
    void stepKeepsTheSampleUnderTheCap() {
        for (long total : new long[] {4097, 10_000, 65_536, 1_000_000, 32L * 128 * 128 * 4}) {
            int step = MountedDutyCheck.sampleStep(total);
            assertTrue(total <= (long) MountedDutyCheck.MAX_SAMPLED_COLUMNS * step * step, "cap holds for " + total);
            if (step > 1) {
                assertTrue(total > (long) MountedDutyCheck.MAX_SAMPLED_COLUMNS * (step - 1) * (step - 1), "no coarser than needed for " + total);
            }
        }
        assertEquals(2, MountedDutyCheck.sampleStep(4097));
    }

    @Test
    void firstSampleLiesOnTheCommonGrid() {
        assertEquals(0, MountedDutyCheck.firstSample(0, 10, 3));
        assertEquals(3, MountedDutyCheck.firstSample(1, 10, 3));
        assertEquals(-3, MountedDutyCheck.firstSample(-4, 10, 3));
        // An area narrower than the step that holds no grid line is sampled at its own edge.
        assertEquals(5, MountedDutyCheck.firstSample(5, 6, 4));
    }

    @Test
    void cacheHashIgnoresNamesButNotGeometry() {
        UUID id = UUID.randomUUID();
        var a = new AreaEntry(id, new RectArea(0, 0, 0, 5, 5, 5), "one");
        var renamed = new AreaEntry(id, new RectArea(0, 0, 0, 5, 5, 5), "two");
        var moved = new AreaEntry(id, new RectArea(0, 0, 0, 6, 5, 5), "one");
        assertEquals(MountedDutyCheck.areasHash(List.of(a)), MountedDutyCheck.areasHash(List.of(renamed)));
        assertNotEquals(MountedDutyCheck.areasHash(List.of(a)), MountedDutyCheck.areasHash(List.of(moved)));
    }
}
