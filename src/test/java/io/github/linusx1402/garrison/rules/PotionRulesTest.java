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

    private static final double FAR = Double.POSITIVE_INFINITY;

    private static boolean start(int level, int near, boolean strong, double targeting, double other, int active) {
        return PotionRules.canStart(level, near, strong, targeting, other, active, false, false, false);
    }

    @Test
    void levelFollowsTheWave() {
        assertEquals(0, PotionRules.level(false, 0));
        assertEquals(0, PotionRules.level(false, 6));
        assertEquals(1, PotionRules.level(true, 0));
        assertEquals(1, PotionRules.level(true, 2));
        assertEquals(2, PotionRules.level(true, 3));
        assertEquals(2, PotionRules.level(true, 4));
        assertEquals(3, PotionRules.level(true, 5));
        assertEquals(3, PotionRules.level(true, 9));
    }

    @Test
    void levelTable() {
        assertEquals(6.0, PotionRules.minTargetingDistance(0));
        assertEquals(5.0, PotionRules.minTargetingDistance(1));
        assertEquals(4.0, PotionRules.minTargetingDistance(2));
        assertEquals(3.0, PotionRules.minTargetingDistance(3));
        assertEquals(2, PotionRules.minEnemies(0));
        assertEquals(1, PotionRules.minEnemies(1));
        assertEquals(1, PotionRules.maxEffects(0));
        assertEquals(1, PotionRules.maxEffects(1));
        assertEquals(2, PotionRules.maxEffects(2));
        assertEquals(2, PotionRules.maxEffects(3));
        assertEquals(600, PotionRules.pauseTicks(0));
        assertEquals(400, PotionRules.pauseTicks(1));
        assertEquals(200, PotionRules.pauseTicks(2));
        assertEquals(100, PotionRules.pauseTicks(3));
        assertEquals(24.0, PotionRules.watch(0));
        assertEquals(24.0, PotionRules.watch(1));
        assertEquals(32.0, PotionRules.watch(2));
        assertEquals(32.0, PotionRules.watch(3));
        assertEquals(16.0, PotionRules.countRadius(0));
        assertEquals(32.0, PotionRules.countRadius(3));
    }

    @Test
    void minimumEnemies() {
        assertFalse(start(0, 1, false, 10, FAR, 0));
        assertTrue(start(0, 2, false, 10, FAR, 0));
        assertTrue(start(0, 1, true, 10, FAR, 0));
        assertFalse(start(0, 0, true, 10, FAR, 0));
        assertTrue(start(1, 1, false, 10, FAR, 0));
        assertTrue(start(3, 1, false, 10, FAR, 0));
        assertFalse(start(1, 0, false, FAR, FAR, 0));
    }

    @Test
    void targetingEnemyDistanceByLevel() {
        assertTrue(start(0, 2, false, 6.0, FAR, 0));
        assertFalse(start(0, 2, false, 5.9, FAR, 0));
        assertTrue(start(1, 1, false, 5.0, FAR, 0));
        assertFalse(start(1, 1, false, 4.9, FAR, 0));
        assertTrue(start(2, 1, false, 4.0, FAR, 0));
        assertFalse(start(2, 1, false, 3.9, FAR, 0));
        assertTrue(start(3, 1, false, 3.0, FAR, 0));
        assertFalse(start(3, 1, false, 2.9, FAR, 0));
    }

    @Test
    void enemyNotTargetingOnlyBlocksWithinThree() {
        for (int level = 0; level <= 3; level++) {
            assertTrue(start(level, 2, false, FAR, 3.0, 0), "level " + level);
            assertFalse(start(level, 2, false, FAR, 2.9, 0), "level " + level);
            assertTrue(start(level, 2, false, FAR, 4.0, 0), "level " + level);
        }
    }

    @Test
    void effectsAtOnce() {
        assertFalse(start(0, 2, false, 10, FAR, 1));
        assertFalse(start(1, 1, false, 10, FAR, 1));
        assertTrue(start(2, 1, false, 10, FAR, 1));
        assertFalse(start(2, 1, false, 10, FAR, 2));
        assertTrue(start(3, 1, false, 10, FAR, 1));
        assertFalse(start(3, 1, false, 10, FAR, 2));
    }

    @Test
    void canStartRefusesWhenBusyRetreatingOrPaused() {
        assertTrue(PotionRules.canStart(1, 1, false, 10, FAR, 0, false, false, false));
        assertFalse(PotionRules.canStart(1, 1, false, 10, FAR, 0, true, false, false));
        assertFalse(PotionRules.canStart(1, 1, false, 10, FAR, 0, false, true, false));
        assertFalse(PotionRules.canStart(1, 1, false, 10, FAR, 0, false, false, true));
    }

    @Test
    void availableKindsSkipRunningEffects() {
        Set<PotionKind> none = EnumSet.noneOf(PotionKind.class);
        assertEquals(ALL, PotionRules.availableKinds(ALL, none, false));
        assertEquals(EnumSet.of(PotionKind.SWIFTNESS, PotionKind.TURTLE_MASTER),
                PotionRules.availableKinds(ALL, EnumSet.of(PotionKind.STRENGTH), true));
        assertEquals(EnumSet.of(PotionKind.STRENGTH),
                PotionRules.availableKinds(ALL, EnumSet.of(PotionKind.SWIFTNESS, PotionKind.TURTLE_MASTER), false));
    }

    @Test
    void secondEffectIsNeverTurtleOffAPost() {
        assertEquals(EnumSet.of(PotionKind.SWIFTNESS),
                PotionRules.availableKinds(ALL, EnumSet.of(PotionKind.STRENGTH), false));
        assertNull(PotionRules.pick(false, false, true,
                PotionRules.availableKinds(EnumSet.of(PotionKind.TURTLE_MASTER), EnumSet.of(PotionKind.STRENGTH), false)));
    }

    @Test
    void bellResistanceDoesNotBlockStrength() {
        // the caller reports turtle master only for resistance together with slowness: no active kinds at all
        Set<PotionKind> available = PotionRules.availableKinds(ALL, EnumSet.noneOf(PotionKind.class), false);
        assertEquals(PotionKind.STRENGTH, PotionRules.pick(false, false, false, available));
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
