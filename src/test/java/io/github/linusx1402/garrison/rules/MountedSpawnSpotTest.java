package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.worldgen.HorsePens;
import io.github.linusx1402.garrison.worldgen.HorsePens.PieceRef;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

class MountedSpawnSpotTest {
    /** The pen covers x and z 0..4 with its ground layer at y 0, so the feet level outside is 1. */
    private static final BoundingBox PEN = new BoundingBox(0, 0, 0, 4, 4, 4);
    private static final BoundingBox VILLAGE = new BoundingBox(-32, 0, -32, 32, 10, 32);
    private static final BoundingBox CHUNK = new BoundingBox(-32, -64, -32, 32, 319, 32);

    /** Flat floor at y 0 and air above, with single cells overridden. */
    private static final class FakeGrid implements Rideable.Grid {
        private final Map<BlockPos, Rideable.Kind> cells = new HashMap<>();
        private int floorY = 0;

        @Override
        public Rideable.Kind kind(int x, int y, int z) {
            Rideable.Kind kind = cells.get(new BlockPos(x, y, z));
            if (kind != null) return kind;
            return y <= floorY ? Rideable.Kind.FLOOR : Rideable.Kind.AIR;
        }

        void set(int x, int y, int z, Rideable.Kind kind) {
            cells.put(new BlockPos(x, y, z), kind);
        }

        /** Fills every column of a square at one height. */
        void layer(int from, int to, int y, Rideable.Kind kind) {
            for (int x = from; x <= to; x++) for (int z = from; z <= to; z++) set(x, y, z, kind);
        }
    }

    private static Optional<BlockPos> find(FakeGrid grid, int radius) {
        return MountedSpawnSpot.find(PEN, List.of(VILLAGE), radius, CHUNK, grid);
    }

    private static boolean overlapsPen(BlockPos spot) {
        return spot.getX() + 1 >= PEN.minX() && spot.getX() <= PEN.maxX()
                && spot.getZ() + 1 >= PEN.minZ() && spot.getZ() <= PEN.maxZ();
    }

    @Test
    void openGroundGivesTheFirstSpotNextToThePen() {
        assertEquals(Optional.of(new BlockPos(-2, 1, -2)), find(new FakeGrid(), 8));
    }

    @Test
    void neverInsideThePenEvenWhenOnlyThePenIsFree() {
        FakeGrid grid = new FakeGrid();
        grid.layer(-20, 20, 1, Rideable.Kind.SOLID);
        for (int x = 0; x <= 4; x++) for (int z = 0; z <= 4; z++) grid.set(x, 1, z, Rideable.Kind.AIR);
        assertEquals(Optional.empty(), find(grid, 8));
        BlockPos open = find(new FakeGrid(), 8).orElseThrow();
        assertTrue(!overlapsPen(open));
    }

    @Test
    void skipsFencesWallsAndDoors() {
        for (Rideable.Kind kind : new Rideable.Kind[] {Rideable.Kind.FENCE, Rideable.Kind.DOOR}) {
            for (int layer = 0; layer < MountedSpawnSpot.MOUNTED_HEADROOM; layer++) {
                FakeGrid grid = new FakeGrid();
                grid.set(-1, 1 + layer, -1, kind);
                // The first candidate covers (-1,-1), the next one along z does not.
                assertEquals(Optional.of(new BlockPos(-2, 1, 0)), find(grid, 8), kind + " at layer " + layer);
            }
        }
    }

    @Test
    void skipsACeilingTwoBlocksUp() {
        FakeGrid grid = new FakeGrid();
        grid.set(-2, 3, -2, Rideable.Kind.SOLID);
        assertEquals(Optional.of(new BlockPos(-2, 1, -1)), find(grid, 8));
    }

    @Test
    void needsFootingUnderAllFourColumns() {
        FakeGrid grid = new FakeGrid();
        grid.set(-2, 0, -2, Rideable.Kind.WATER);
        assertEquals(Optional.of(new BlockPos(-2, 1, -1)), find(grid, 8));
    }

    @Test
    void followsGroundOneBlockHigher() {
        FakeGrid grid = new FakeGrid();
        grid.floorY = 1;
        assertEquals(Optional.of(new BlockPos(-2, 2, -2)), find(grid, 8));
    }

    @Test
    void footprintAcrossTheChunkEdgeIsSkipped() {
        // x -2 is outside this chunk box, so the first candidates cross its edge.
        BoundingBox chunk = new BoundingBox(-1, -64, -16, 14, 319, 15);
        Optional<BlockPos> spot = MountedSpawnSpot.find(PEN, List.of(VILLAGE), 8, chunk, new FakeGrid());
        assertEquals(Optional.of(new BlockPos(-1, 1, -2)), spot);
    }

    @Test
    void noValidSpotGivesEmpty() {
        FakeGrid grid = new FakeGrid();
        grid.floorY = -10;
        assertEquals(Optional.empty(), find(grid, 8));
    }

    @Test
    void radiusBoundsTheSearch() {
        FakeGrid grid = new FakeGrid();
        grid.layer(-20, 20, 1, Rideable.Kind.SOLID);
        // One free 2 x 2 spot, three blocks from the pen's east edge.
        for (int x = 7; x <= 8; x++) for (int z = 1; z <= 2; z++) grid.set(x, 1, z, Rideable.Kind.AIR);
        assertEquals(Optional.empty(), find(grid, 2));
        assertEquals(Optional.of(new BlockPos(7, 1, 1)), find(grid, 3));
    }

    @Test
    void staysInsideTheVillageBoxes() {
        // Only the pen and a strip east of it belong to the village.
        BoundingBox strip = new BoundingBox(5, 0, 0, 7, 4, 4);
        assertEquals(Optional.of(new BlockPos(5, 1, 0)),
                MountedSpawnSpot.find(PEN, List.of(PEN, strip), 8, CHUNK, new FakeGrid()));
        assertEquals(Optional.empty(), MountedSpawnSpot.find(PEN, List.of(PEN), 8, CHUNK, new FakeGrid()));
    }

    private static Optional<ChunkPos> owner(BoundingBox pen, BoundingBox... village) {
        Optional<ChunkPos> owner = MountedSpawnSpot.ownerChunk(pen, List.of(village), 8);
        List<BoundingBox> reversed = new ArrayList<>(List.of(village));
        Collections.reverse(reversed);
        assertEquals(owner, MountedSpawnSpot.ownerChunk(pen, reversed, 8), "order of the village boxes");
        return owner;
    }

    @Test
    void penInsideOneChunkIsOwnedByIt() {
        BoundingBox pen = new BoundingBox(5, 0, 5, 9, 4, 9);
        assertEquals(Optional.of(new ChunkPos(0, 0)), owner(pen, pen, new BoundingBox(0, 0, 0, 15, 4, 15)));
    }

    @Test
    void penAcrossTwoChunksHasOneOwnerWithTheMostRoom() {
        BoundingBox pen = new BoundingBox(10, 0, 4, 17, 4, 11);
        assertEquals(Optional.of(new ChunkPos(0, 0)), owner(pen, pen, new BoundingBox(0, 0, 0, 31, 4, 15)));
        // Only the village's eastern part has room: the chunk there owns the pen.
        assertEquals(Optional.of(new ChunkPos(1, 0)), owner(pen, pen, new BoundingBox(16, 0, 0, 31, 4, 15)));
    }

    @Test
    void tiesGoToTheLowestChunk() {
        // Centred on the corner of four chunks: all four have the same room.
        BoundingBox pen = new BoundingBox(12, 0, 12, 19, 4, 19);
        assertEquals(Optional.of(new ChunkPos(0, 0)), owner(pen, pen, new BoundingBox(0, 0, 0, 31, 4, 31)));
        // Without the north west quarter the lowest x wins before the lowest z.
        assertEquals(Optional.of(new ChunkPos(0, 1)),
                owner(pen, pen, new BoundingBox(16, 0, 0, 31, 4, 15), new BoundingBox(0, 0, 16, 31, 4, 31)));
    }

    @Test
    void noFootprintMeansNoOwner() {
        assertEquals(Optional.empty(), owner(PEN, PEN));
        // one column wide: no 2 x 2 footprint fits
        assertEquals(Optional.empty(), owner(PEN, PEN, new BoundingBox(6, 0, 0, 6, 4, 4)));
    }

    @Test
    void sameInputGivesSameSpot() {
        FakeGrid grid = new FakeGrid();
        grid.set(-2, 1, -2, Rideable.Kind.FENCE);
        assertEquals(find(grid, 8), find(grid, 8));
    }

    @Test
    void aCowPenBetweenTheHorsePenAndTheStreetIsSkipped() {
        BoundingBox cows = new BoundingBox(5, 0, 0, 9, 4, 4);
        BoundingBox street = new BoundingBox(10, 0, -8, 16, 1, 12);
        List<PieceRef> pieces = List.of(new PieceRef("minecraft:village/common/animals/horses_1", new BoundingBox(1, 0, 1, 3, 2, 3)),
                new PieceRef("minecraft:village/plains/houses/plains_stable_1", PEN),
                new PieceRef("minecraft:village/plains/houses/plains_animal_pen_2", cows),
                new PieceRef("minecraft:village/plains/streets/straight_01", street));
        BlockPos anywhere = MountedSpawnSpot.find(PEN, pieces.stream().map(PieceRef::box).toList(), 8, CHUNK, new FakeGrid()).orElseThrow();
        assertTrue(!street.isInside(anywhere.getX(), 0, anywhere.getZ()), "setup: the cow pen is nearer than the street: " + anywhere);
        BlockPos spot = MountedSpawnSpot.find(PEN, HorsePens.openGround(pieces), 8, CHUNK, new FakeGrid()).orElseThrow();
        assertTrue(spot.getX() >= street.minX() && spot.getX() + 1 <= street.maxX(), "spot is not on the street: " + spot);
    }

    @Test
    void aRoofThreeAboveTheFloorTakesAHorseButNoCamel() {
        FakeGrid grid = new FakeGrid();
        grid.layer(-20, 20, 4, Rideable.Kind.SOLID);
        assertTrue(find(grid, 8).isPresent());
        assertEquals(Optional.empty(), MountedSpawnSpot.find(PEN, List.of(VILLAGE), 8, CHUNK, grid, 4));
    }
}
