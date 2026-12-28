package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class MountClicksTest {
    @Test
    void mountAndEveryRiderLightUpOnce() {
        // entity ids: guard 1 on mount 9 together with guard 2
        assertEquals(List.of(9, 1, 2), List.copyOf(MountClicks.together(1, 9, List.of(1, 2))));
        assertEquals(List.of(9, 2, 1), List.copyOf(MountClicks.together(2, 9, List.of(1, 2))));
    }

    @Test
    void aGuardOnFootLightsUpAlone() {
        assertEquals(List.of(1), List.copyOf(MountClicks.together(1, null, List.of())));
    }

    @Test
    void aSingleGuardOnAHorseLightsUpWithTheHorse() {
        assertEquals(List.of(5, 1), List.copyOf(MountClicks.together(1, 5, List.of(1))));
    }

    @Test
    void aSelectedGuardOnFootIsSentToTheFreeSeat() {
        assertTrue(MountClicks.sendsToFreeSeat(true, 2, 1, true));
    }

    @Test
    void everyOtherClickKeepsSelectingTheDriver() {
        assertFalse(MountClicks.sendsToFreeSeat(true, 2, 2, true), "two guards on the camel");
        assertFalse(MountClicks.sendsToFreeSeat(false, 2, 1, true), "the selected guard already rides");
        assertFalse(MountClicks.sendsToFreeSeat(true, 2, 1, false), "the rider is the selected guard itself, or not a guard");
        assertFalse(MountClicks.sendsToFreeSeat(true, 2, 0, false), "an empty camel is an ordinary mount target");
        assertFalse(MountClicks.sendsToFreeSeat(true, 1, 1, true), "no free seat");
        assertFalse(MountClicks.sendsToFreeSeat(null, null), "nothing aimed, nothing selected");
    }
}
