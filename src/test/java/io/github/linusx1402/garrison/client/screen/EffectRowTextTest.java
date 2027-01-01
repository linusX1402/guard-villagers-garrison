package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class EffectRowTextTest {
    @Test
    void timeIsMinutesAndSeconds() {
        assertEquals("0:00", EffectRowText.time(0));
        assertEquals("0:01", EffectRowText.time(1));
        assertEquals("0:30", EffectRowText.time(600));
        assertEquals("1:00", EffectRowText.time(1200));
        assertEquals("3:05", EffectRowText.time(3700));
        assertEquals("70:00", EffectRowText.time(84000));
    }

    @Test
    void shownLeavesRoomForTheMoreCell() {
        assertEquals(3, EffectRowText.shown(3, 10));
        assertEquals(10, EffectRowText.shown(10, 10));
        assertEquals(9, EffectRowText.shown(11, 10));
        assertEquals(4, EffectRowText.shown(7, 5));
    }
}
