package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FightStateTest {
    @Test
    void startsOutsideAFight() {
        FightState f = new FightState();
        assertFalse(f.inFight());
        assertFalse(f.paused());
    }

    @Test
    void targetOrHitStartsAFight() {
        FightState a = new FightState();
        a.tick(10, true, false, false);
        assertTrue(a.inFight());
        FightState b = new FightState();
        b.tick(10, false, true, false);
        assertTrue(b.inFight());
    }

    @Test
    void pauseRunsOutAfterTheGivenTicksEvenInAnEndlessFight() {
        FightState f = new FightState();
        f.tick(10, true, false, false);
        f.drinkFinished(400);
        for (int i = 0; i < 39; i++) {
            f.tick(10, true, false, false);
        }
        assertTrue(f.paused());
        f.tick(10, true, false, false);
        assertFalse(f.paused());
    }

    @Test
    void pauseSurvivesTheEndOfTheFight() {
        FightState f = new FightState();
        f.drinkFinished(600);
        for (int i = 0; i < 25; i++) {
            f.tick(10, false, false, false);
        }
        assertFalse(f.inFight());
        assertTrue(f.paused());
    }

    @Test
    void interruptedDrinkPausesForOneHundredTicks() {
        FightState f = new FightState();
        f.drinkInterrupted();
        assertTrue(f.paused());
        for (int i = 0; i < 9; i++) {
            f.tick(10, true, false, false);
        }
        assertTrue(f.paused());
        f.tick(10, true, false, false);
        assertFalse(f.paused());
    }

    @Test
    void interruptionDoesNotShortenALongerPause() {
        FightState f = new FightState();
        f.drinkFinished(300);
        f.drinkInterrupted();
        for (int i = 0; i < 29; i++) {
            f.tick(10, true, false, false);
        }
        assertTrue(f.paused());
    }

    @Test
    void fightEndsAfterPauseWithoutTargetOrHit() {
        FightState f = new FightState();
        f.tick(10, true, false, false);
        for (int i = 0; i < 19; i++) {
            f.tick(10, false, false, false);
        }
        assertTrue(f.inFight());
        f.tick(10, false, false, false);
        assertFalse(f.inFight());
    }

    @Test
    void aHitKeepsTheFightAlive() {
        FightState f = new FightState();
        for (int i = 0; i < 50; i++) {
            f.tick(10, false, i % 10 == 0, false);
        }
        assertTrue(f.inFight());
    }

    @Test
    void targetClearedByTheDrinkDoesNotEndTheFight() {
        FightState f = new FightState();
        f.tick(10, true, false, false);
        for (int i = 0; i < 100; i++) {
            f.tick(10, false, false, true);
        }
        assertTrue(f.inFight());
    }

    @Test
    void resetClears() {
        FightState f = new FightState();
        f.tick(10, true, false, false);
        f.drinkFinished(600);
        f.reset();
        assertFalse(f.paused());
        assertFalse(f.inFight());
    }
}
