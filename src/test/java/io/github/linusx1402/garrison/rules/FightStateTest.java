package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FightStateTest {
    @Test
    void startsOutsideAFight() {
        FightState f = new FightState();
        assertFalse(f.inFight());
        assertFalse(f.drankThisFight());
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
    void oneDrinkPerFightEvenWhenTheEffectRunsOut() {
        FightState f = new FightState();
        f.tick(10, true, false, false);
        f.drinkFinished();
        for (int i = 0; i < 100; i++) {
            f.tick(10, true, false, false);
        }
        assertTrue(f.drankThisFight());
    }

    @Test
    void fightEndsAfterPauseWithoutTargetOrHit() {
        FightState f = new FightState();
        f.tick(10, true, false, false);
        f.drinkFinished();
        for (int i = 0; i < 19; i++) {
            f.tick(10, false, false, false);
        }
        assertTrue(f.drankThisFight());
        assertTrue(f.inFight());
        f.tick(10, false, false, false);
        assertFalse(f.drankThisFight());
        assertFalse(f.inFight());
    }

    @Test
    void aHitKeepsTheFightAlive() {
        FightState f = new FightState();
        f.drinkFinished();
        for (int i = 0; i < 50; i++) {
            f.tick(10, false, i % 10 == 0, false);
        }
        assertTrue(f.drankThisFight());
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
    void interruptedDrinkLeavesTheFlagOff() {
        FightState f = new FightState();
        f.tick(10, true, false, false);
        f.tick(10, false, false, true);
        assertFalse(f.drankThisFight());
    }

    @Test
    void resetClears() {
        FightState f = new FightState();
        f.tick(10, true, false, false);
        f.drinkFinished();
        f.reset();
        assertFalse(f.drankThisFight());
        assertFalse(f.inFight());
    }
}
