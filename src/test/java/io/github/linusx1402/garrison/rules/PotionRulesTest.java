package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PotionRulesTest {
    private static final Set<PotionKind> ALL = EnumSet.of(PotionKind.STRENGTH, PotionKind.SWIFTNESS,
            PotionKind.TURTLE_MASTER);

    @Test
    void seriousFights() {
        assertFalse(PotionRules.serious(false, 1, false));
        assertFalse(PotionRules.serious(false, 2, false));
        assertTrue(PotionRules.serious(false, 3, false));
        assertTrue(PotionRules.serious(true, 0, false));
        assertTrue(PotionRules.serious(false, 1, true));
    }

    @Test
    void canStartBaseCase() {
        assertTrue(PotionRules.canStart(true, 15, false, false, false, false));
        assertTrue(PotionRules.canStart(true, PotionRules.CLOSE, false, false, false, false));
        assertTrue(PotionRules.canStart(true, PotionRules.WATCH, false, false, false, false));
    }

    @Test
    void canStartRefuses() {
        assertFalse(PotionRules.canStart(false, 15, false, false, false, false));
        assertFalse(PotionRules.canStart(true, 7.9, false, false, false, false));
        assertFalse(PotionRules.canStart(true, 24.1, false, false, false, false));
        assertFalse(PotionRules.canStart(true, 15, true, false, false, false));
        assertFalse(PotionRules.canStart(true, 15, false, true, false, false));
        assertFalse(PotionRules.canStart(true, 15, false, false, true, false));
        assertFalse(PotionRules.canStart(true, 15, false, false, false, true));
    }

    @Test
    void pickMelee() {
        assertEquals(PotionKind.STRENGTH, PotionRules.pick(false, false, false, ALL));
        assertEquals(PotionKind.SWIFTNESS, PotionRules.pick(false, false, false,
                EnumSet.of(PotionKind.SWIFTNESS, PotionKind.TURTLE_MASTER)));
        assertNull(PotionRules.pick(false, false, false, EnumSet.of(PotionKind.TURTLE_MASTER)));
    }

    @Test
    void pickRangedNeverStrength() {
        assertEquals(PotionKind.SWIFTNESS, PotionRules.pick(true, false, false, ALL));
        assertNull(PotionRules.pick(true, false, false, EnumSet.of(PotionKind.STRENGTH)));
        assertNull(PotionRules.pick(true, true, true, EnumSet.of(PotionKind.STRENGTH)));
    }

    @Test
    void turtleOnlyOnPostOrOutnumbered() {
        Set<PotionKind> turtle = EnumSet.of(PotionKind.TURTLE_MASTER);
        assertNull(PotionRules.pick(false, false, false, turtle));
        assertEquals(PotionKind.TURTLE_MASTER, PotionRules.pick(false, true, false, turtle));
        assertEquals(PotionKind.TURTLE_MASTER, PotionRules.pick(true, false, true, turtle));
    }

    @Test
    void pickIgnoresFireResistanceAndEmpty() {
        assertNull(PotionRules.pick(false, true, true, EnumSet.noneOf(PotionKind.class)));
        assertNull(PotionRules.pick(false, true, true, EnumSet.of(PotionKind.FIRE_RESISTANCE)));
    }

    @Test
    void outnumberedNeedsThreeAndMore() {
        assertFalse(PotionRules.outnumbered(2, 0));
        assertFalse(PotionRules.outnumbered(3, 3));
        assertFalse(PotionRules.outnumbered(4, 5));
        assertTrue(PotionRules.outnumbered(3, 2));
        assertTrue(PotionRules.outnumbered(5, 1));
    }

    @Test
    void fireLavaAlways() {
        assertTrue(PotionRules.fireNeed(true, 0, 1f, false, false, false));
        assertTrue(PotionRules.fireNeed(true, 0, 1f, true, true, false));
        assertFalse(PotionRules.fireNeed(true, 0, 1f, false, false, true));
    }

    @Test
    void fireBurningTicks() {
        assertTrue(PotionRules.fireNeed(false, 61, 1f, false, false, false));
        assertFalse(PotionRules.fireNeed(false, 60, 1f, false, false, false));
        assertFalse(PotionRules.fireNeed(false, 40, 1f, false, false, false));
        assertFalse(PotionRules.fireNeed(false, 0, 1f, false, false, false));
    }

    @Test
    void fireLowHealthNeedsMoreThanFortyTicks() {
        assertTrue(PotionRules.fireNeed(false, 41, 0.49f, false, false, false));
        assertFalse(PotionRules.fireNeed(false, 40, 0.1f, false, false, false));
        assertFalse(PotionRules.fireNeed(false, 41, 0.5f, false, false, false));
    }

    @Test
    void fireWaterRainAndActiveEffectSayNo() {
        assertFalse(PotionRules.fireNeed(false, 200, 0.1f, true, false, false));
        assertFalse(PotionRules.fireNeed(false, 200, 0.1f, false, true, false));
        assertFalse(PotionRules.fireNeed(false, 200, 0.1f, false, false, true));
    }
}
