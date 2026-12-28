package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
