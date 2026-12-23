package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class DisplayNamesTest {
    @Test
    void emptyNamesFallBackToNumbers() {
        assertEquals("Post 3", DisplayNames.post("", 2));
        assertEquals("Post 1", DisplayNames.post("  ", 0));
        assertEquals("Route 2", DisplayNames.route("", 1));
    }

    @Test
    void realNamesWin() {
        assertEquals("Gate", DisplayNames.post("Gate", 4));
        assertEquals("North loop", DisplayNames.route("North loop", 0));
    }
}
