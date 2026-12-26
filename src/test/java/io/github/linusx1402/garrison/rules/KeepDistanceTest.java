package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.rules.KeepDistance.Point;
import java.util.List;
import org.junit.jupiter.api.Test;

class KeepDistanceTest {
    private static final Point HERE = new Point(0, 0);

    @Test void ridesOffOnlyWhenAnEnemyIsClose() {
        assertTrue(KeepDistance.tooClose(9.5, 12));
        assertFalse(KeepDistance.tooClose(9.7, 12));
        assertFalse(KeepDistance.tooClose(KeepDistance.nearest(HERE, List.of()), 12));
    }

    @Test void minds_every_enemy_not_only_the_target() {
        Point target = new Point(6, 0);
        List<Point> enemies = List.of(target, new Point(-10, 0));
        // West is furthest from the target but next to the second enemy; north is clear of both.
        assertEquals(1, KeepDistance.pick(HERE, List.of(new Point(-8, 0), new Point(-2, 11)), enemies, target, 12, 14));
    }

    @Test void doesNotRideThroughAnEnemy() {
        Point enemy = new Point(5, 0);
        List<Point> spots = List.of(new Point(16, 0), new Point(-5, 0));
        assertEquals(1, KeepDistance.pick(HERE, spots, List.of(enemy), enemy, 12, 14));
    }

    @Test void staysInRangeOfTheTarget() {
        Point target = new Point(6, 0);
        assertEquals(1, KeepDistance.pick(HERE, List.of(new Point(-14, 0), new Point(-6, 0)), List.of(target), target, 12, 14));
    }

    @Test void staysWhenNothingIsBetter() {
        Point target = new Point(9, 0);
        assertEquals(-1, KeepDistance.pick(HERE, List.of(new Point(1, 0), new Point(0, 1)), List.of(target), target, 12, 14));
    }
}
