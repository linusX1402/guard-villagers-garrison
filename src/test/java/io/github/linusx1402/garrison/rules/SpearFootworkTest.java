package io.github.linusx1402.garrison.rules;

import static io.github.linusx1402.garrison.rules.SpearFootwork.Phase.BACK_OFF;
import static io.github.linusx1402.garrison.rules.SpearFootwork.Phase.CHARGE;
import static io.github.linusx1402.garrison.rules.SpearFootwork.Phase.JAB;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SpearFootworkTest {
    private static final double NEAR = 2.0;

    @Test
    void chargesUntilContact() {
        SpearFootwork f = new SpearFootwork();
        assertEquals(CHARGE, f.tick(false, 8, NEAR, true));
        assertEquals(CHARGE, f.tick(false, 3, NEAR, true));
    }

    @Test
    void hitStartsBackOff() {
        SpearFootwork f = new SpearFootwork();
        assertEquals(BACK_OFF, f.tick(true, 3, NEAR, true));
    }

    @Test
    void jabsWhenTheEnemyArrivesBeforeTheSpearIsReady() {
        SpearFootwork f = new SpearFootwork();
        assertEquals(JAB, f.tick(false, 1.5, NEAR, true));
        assertEquals(SpearFootwork.JAB_LIMIT, f.jabTicks());
    }

    @Test
    void hitWithoutRoomJabs() {
        SpearFootwork f = new SpearFootwork();
        assertEquals(JAB, f.tick(true, 3, NEAR, false));
    }

    @Test
    void backOffEndsAtChargeDistance() {
        SpearFootwork f = new SpearFootwork();
        f.tick(true, 3, NEAR, true);
        assertEquals(BACK_OFF, f.tick(false, 4, NEAR, true));
        assertEquals(CHARGE, f.tick(false, 5.6, NEAR, true));
    }

    @Test
    void backOffTimesOutAndChargesWhenThereIsSomeRoom() {
        SpearFootwork f = new SpearFootwork();
        f.tick(true, 3, NEAR, true);
        for (int i = 0; i < SpearFootwork.BACK_OFF_LIMIT - 1; i++) assertEquals(BACK_OFF, f.tick(false, 3.5, NEAR, true));
        assertEquals(CHARGE, f.tick(false, 3.5, NEAR, true));
    }

    @Test
    void jabsSoonWhenTheEnemyKeepsUp() {
        SpearFootwork f = new SpearFootwork();
        f.tick(true, 3, NEAR, true);
        assertEquals(SpearFootwork.JAB_MIN, f.jabTicks());
        for (int i = 0; i < SpearFootwork.GAIN_CHECK - 1; i++) assertEquals(BACK_OFF, f.tick(false, 2.2, NEAR, true));
        assertEquals(JAB, f.tick(false, 2.2, NEAR, true));
        assertEquals(SpearFootwork.JAB_LIMIT, f.jabTicks());
    }

    @Test
    void corneredBackOffBecomesJab() {
        SpearFootwork f = new SpearFootwork();
        f.tick(true, 3, NEAR, true);
        assertEquals(JAB, f.tick(false, 2.5, NEAR, false));
    }

    @Test
    void jabTriesToBackOffAgainOnceThereIsRoom() {
        SpearFootwork f = new SpearFootwork();
        f.tick(true, 3, NEAR, false);
        for (int i = 0; i < SpearFootwork.JAB_MIN - 1; i++) assertEquals(JAB, f.tick(false, 2.5, NEAR, true));
        assertEquals(BACK_OFF, f.tick(false, 2.5, NEAR, true));
    }

    @Test
    void jabStaysWhileCorneredUntilTheEnemyLeaves() {
        SpearFootwork f = new SpearFootwork();
        f.tick(true, 3, NEAR, false);
        for (int i = 0; i < 200; i++) assertEquals(JAB, f.tick(false, 2.5, NEAR, false));
        assertEquals(CHARGE, f.tick(false, 6, NEAR, false));
    }

    @Test
    void jabEndsAtChargeDistanceForRangedEnemies() {
        SpearFootwork f = new SpearFootwork();
        f.tick(true, 3, NEAR, false);
        assertEquals(CHARGE, f.tick(false, 5.5, NEAR, true));
    }

    @Test
    void resetReturnsToCharge() {
        SpearFootwork f = new SpearFootwork();
        f.tick(true, 3, NEAR, true);
        f.reset();
        assertEquals(CHARGE, f.phase());
    }
}
