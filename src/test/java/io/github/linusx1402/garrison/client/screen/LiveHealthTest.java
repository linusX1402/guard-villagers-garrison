package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LiveHealthTest {
    @Test
    void livePickedWhileLoadedAndAlive() {
        assertEquals(7f, LiveHealth.pick(true, 7f, 20f));
    }

    @Test
    void snapshotWhenNotLoadedOrDead() {
        assertEquals(20f, LiveHealth.pick(false, 7f, 20f));
    }
}
