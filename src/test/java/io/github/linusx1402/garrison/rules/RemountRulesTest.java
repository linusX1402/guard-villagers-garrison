package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class RemountRulesTest {
    @Test
    void notUnseatedIsNeverInWindow() {
        assertFalse(RemountRules.inWindow(100, 0, 200));
    }

    @Test
    void insideAndOnTheEdge() {
        assertTrue(RemountRules.inWindow(150, 100, 200));
        assertTrue(RemountRules.inWindow(300, 100, 200));
    }

    @Test
    void pastTheWindow() {
        assertFalse(RemountRules.inWindow(301, 100, 200));
    }

    @Test
    void clockBeforeUnseatIsOutside() {
        assertFalse(RemountRules.inWindow(50, 100, 200));
    }
}
