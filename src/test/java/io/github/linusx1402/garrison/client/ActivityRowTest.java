package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.linusx1402.garrison.client.screen.widget.ActivityRow;
import org.junit.jupiter.api.Test;

class ActivityRowTest {
    @Test
    void amountsCarryTheirSign() {
        assertEquals("+6.0", ActivityRow.amount(6));
        assertEquals("-25.0", ActivityRow.amount(-25));
        assertEquals("0.0", ActivityRow.amount(0));
        assertEquals("+0.5", ActivityRow.amount(0.45));
    }

    @Test
    void agesReadInGameTime() {
        assertEquals("age.now", ActivityRow.age(-5).key());
        assertEquals("age.now", ActivityRow.age(1199).key());
        assertEquals(new ActivityRow.Age("age.minutes", 1), ActivityRow.age(1200));
        assertEquals(new ActivityRow.Age("age.minutes", 19), ActivityRow.age(23999));
        assertEquals(new ActivityRow.Age("age.day", 1), ActivityRow.age(24000));
        assertEquals(new ActivityRow.Age("age.days", 2), ActivityRow.age(48000));
    }
}
