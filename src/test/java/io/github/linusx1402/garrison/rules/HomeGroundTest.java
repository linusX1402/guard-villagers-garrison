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
    private static Optional<BlockPos> walk(int floorY, Predicate<BlockPos> loaded, Predicate<BlockPos> fluid) {
        Predicate<BlockPos> inAir = p -> p.getY() > floorY + 1;
        return HomeGround.walk(FROM, HomeGround.MAX_DROP, loaded, inAir, fluid);
    }

    @Test
    void floorRightThereKeepsThePosition() {
        // Standing on the floor: the spot itself is not in the air, so nothing moves.
        assertEquals(Optional.of(FROM), walk(FROM.getY() - 1, ALL_LOADED, p -> false));
    }

    @Test
    void positionThatIsNotInTheAirIsKeptEvenWithoutStandableFooting() {
        // A carpet, a bed or a low room: not in the air, so the position stays as before.
        assertEquals(Optional.of(FROM), HomeGround.walk(FROM, 24, ALL_LOADED, p -> false, p -> true));
    }

    @Test
    void dropOfThreeLandsOnTheFloor() {
        int floorY = FROM.getY() - 4; // floor block 4 below, standing spot 3 below
        assertEquals(Optional.of(FROM.below(3)), walk(floorY, ALL_LOADED, p -> false));
    }

    @Test
    void noFloorWithinTheLimitIsEmpty() {
        assertTrue(walk(FROM.getY() - 40, ALL_LOADED, p -> false).isEmpty());
    }

    @Test
    void floorExactlyAtTheLimitIsFound() {
        assertEquals(Optional.of(FROM.below(24)), walk(FROM.getY() - 25, ALL_LOADED, p -> false));
    }

    @Test
    void unloadedColumnStopsTheWalk() {
        assertTrue(walk(FROM.getY() - 10, p -> p.getY() > FROM.getY() - 5, p -> false).isEmpty());
    }

    @Test
    void unloadedStartIsEmpty() {
        assertTrue(walk(FROM.getY() - 3, p -> false, p -> false).isEmpty());
    }

    @Test
    void firstObstacleEndsTheWalkEvenWithoutHeadroom() {
        // A low room 6 below (no headroom) above a roomy cave 14 below: the guard lands in the low room, never in the cave.
        int lowFloor = FROM.getY() - 7;
        assertEquals(Optional.of(FROM.below(6)), HomeGround.walk(FROM, 24, ALL_LOADED, p -> p.getY() > lowFloor + 1, p -> false));
    }

    @Test
    void bottomSlabIsTheLandingNotSomethingToPassThrough() {
        // The slab block counts as the obstacle: the spot above it is the landing, the cellar below it is never reached.
        int slabY = FROM.getY() - 3;
        assertEquals(Optional.of(FROM.below(2)), HomeGround.walk(FROM, 24, ALL_LOADED, p -> p.getY() > slabY + 1, p -> false));
    }

    @Test
    void waterBelowMeansNoGround() {
        // The first thing below is a lake: no ground, even though a cave floor lies further down.
        int surface = FROM.getY() - 5;
        assertTrue(HomeGround.walk(FROM, 24, ALL_LOADED, p -> p.getY() > surface + 1, p -> p.getY() <= surface + 1).isEmpty());
    }
}
