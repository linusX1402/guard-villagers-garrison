package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

class HomeGroundTest {
    private static final BlockPos FROM = new BlockPos(10, 70, 10);
    private static final Predicate<BlockPos> ALL_LOADED = p -> true;

    /** A world with a floor block at {@code floorY}: the spot above it is standable; everything above is air. */
    private static Optional<BlockPos> walk(int floorY, Predicate<BlockPos> loaded, Predicate<BlockPos> standable) {
        Predicate<BlockPos> inAir = p -> p.getY() > floorY + 1;
        return HomeGround.walk(FROM, HomeGround.MAX_DROP, loaded, inAir, standable);
    }

    @Test
    void floorRightThereKeepsThePosition() {
        // Standing on the floor: the spot itself is not in the air, so nothing moves.
        assertEquals(Optional.of(FROM), walk(FROM.getY() - 1, ALL_LOADED, p -> p.getY() == FROM.getY()));
    }

    @Test
    void positionThatIsNotInTheAirIsKeptEvenWithoutStandableFooting() {
        // A carpet, a bed or a low room: not in the air, so the position stays as before.
        assertEquals(Optional.of(FROM), HomeGround.walk(FROM, 24, ALL_LOADED, p -> false, p -> false));
    }

    @Test
    void dropOfThreeLandsOnTheFloor() {
        int floorY = FROM.getY() - 4; // floor block 4 below, standing spot 3 below
        assertEquals(Optional.of(FROM.below(3)), walk(floorY, ALL_LOADED, p -> p.getY() == floorY + 1));
    }

    @Test
    void noFloorWithinTheLimitIsEmpty() {
        assertTrue(walk(FROM.getY() - 40, ALL_LOADED, p -> p.getY() == FROM.getY() - 39).isEmpty());
    }

    @Test
    void floorExactlyAtTheLimitIsFound() {
        assertEquals(Optional.of(FROM.below(24)), walk(FROM.getY() - 25, ALL_LOADED, p -> p.getY() == FROM.getY() - 24));
    }

    @Test
    void unloadedColumnStopsTheWalk() {
        assertTrue(walk(FROM.getY() - 10, p -> p.getY() > FROM.getY() - 5, p -> p.getY() == FROM.getY() - 9).isEmpty());
    }

    @Test
    void unloadedStartIsEmpty() {
        assertTrue(walk(FROM.getY() - 3, p -> false, p -> true).isEmpty());
    }

    @Test
    void missingHeadroomSkipsTheSpotAndGoesLower() {
        // The first floor has no headroom (not standable); the next one 6 blocks lower does.
        int lowerFloor = FROM.getY() - 7;
        assertEquals(Optional.of(FROM.below(6)), HomeGround.walk(FROM, 24, ALL_LOADED, p -> p.getY() > lowerFloor + 1,
                p -> p.getY() == lowerFloor + 1));
    }
}
