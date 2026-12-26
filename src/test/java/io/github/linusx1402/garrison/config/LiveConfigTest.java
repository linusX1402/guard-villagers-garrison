package io.github.linusx1402.garrison.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.github.linusx1402.garrison.GarrisonConfig;
import org.junit.jupiter.api.Test;

class LiveConfigTest {
    @Test
    void fallsBackToDefaultsWhenNotLoaded() {
        assertFalse(GarrisonConfig.SPEC.isLoaded());
        assertEquals(5, LiveConfig.get(GarrisonConfig.STUCK_AFTER_FAILURES));
        assertEquals(100.0, LiveConfig.get(GarrisonConfig.REPUTATION_THRESHOLD));
        assertEquals("5", LiveConfig.number(GarrisonConfig.STUCK_AFTER_FAILURES));
        assertEquals("100", LiveConfig.number(GarrisonConfig.REPUTATION_THRESHOLD));
        assertEquals("0.01", LiveConfig.number(GarrisonConfig.DECAY_FLOOR));
    }

    @Test
    void ticksFormatAsSecondsAndMinutes() {
        assertEquals("120", LiveConfig.seconds(GarrisonConfig.STUCK_RETRY_TICKS));
        assertEquals("2", LiveConfig.minutes(GarrisonConfig.STUCK_RETRY_TICKS));
        assertEquals("5", LiveConfig.minutes(GarrisonConfig.FOLLOW_HOLD_TIMEOUT_TICKS));
        assertEquals("300", LiveConfig.seconds(GarrisonConfig.FOLLOW_HOLD_TIMEOUT_TICKS));
    }

    @Test
    void formatDropsTrailingZerosAndKeepsOneDecimal() {
        assertEquals("2.5", LiveConfig.format(3000 / 1200.0, 1));
        assertEquals("1.5", LiveConfig.format(30 / 20.0, 1));
        assertEquals("0.25", LiveConfig.format(0.25, 2));
        assertEquals("0", LiveConfig.format(0, 1));
    }
}
