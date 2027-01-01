package io.github.linusx1402.garrison.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.land.VillageFootprint.PieceBox;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class VillageFootprintTest {
    private static ChunkPos c(int x, int z) {
        return new ChunkPos(x, z);
    }

    private static Set<ChunkPos> rect(int x0, int z0, int x1, int z1) {
        Set<ChunkPos> s = new HashSet<>();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) s.add(c(x, z));
        return s;
    }

    @Test
    void emptyInputGivesEmptySet() {
        assertTrue(VillageFootprint.claim(List.of()).isEmpty());
        assertTrue(VillageFootprint.claimFromPois(List.of()).isEmpty());
    }

    @Test
    void singleBoxInsideOneChunkGetsThe3x3() {
        Set<ChunkPos> out = VillageFootprint.claim(List.of(new PieceBox(2, 2, 10, 10)));
        assertEquals(rect(-1, -1, 1, 1), out);
    }

    @Test
    void boxSpanningChunksIncludesEveryTouchedChunkPlusPadding() {
        // Blocks 10..40 in x touch chunks 0..2; z 0..5 touches chunk 0. Padding makes (-1..3, -1..1).
        Set<ChunkPos> out = VillageFootprint.claim(List.of(new PieceBox(10, 0, 40, 5)));
        assertEquals(rect(-1, -1, 3, 1), out);
    }

    @Test
    void negativeCoordinatesUseFloorShift() {
        // Block -1 is chunk -1, block 0 is chunk 0.
        Set<ChunkPos> out = VillageFootprint.claim(List.of(new PieceBox(-5, -5, 5, 5)));
        assertEquals(rect(-2, -2, 1, 1), out);
        Set<ChunkPos> far = VillageFootprint.claim(List.of(new PieceBox(-33, -33, -33, -33)));
        assertEquals(rect(-4, -4, -2, -2), far);
    }

    @Test
    void ringOfBoxesHasItsHoleFilled() {
        // Four long boxes around a 3x3 chunk courtyard (chunks 1..3).
        List<PieceBox> ring = List.of(
                new PieceBox(0, 0, 79, 15), // chunks x0..4, z0
                new PieceBox(0, 64, 79, 79), // z4
                new PieceBox(0, 0, 15, 79), // x0
                new PieceBox(64, 0, 79, 79)); // x4
        Set<ChunkPos> out = VillageFootprint.claim(ring);
        assertEquals(rect(-1, -1, 5, 5), out);
        assertTrue(out.contains(c(2, 2)));
    }

    @Test
    void twoBoxesFiveChunksApartAreBridgedThenDilated() {
        // Chunks (0,0) and (5,0): gap of 4 chunks.
        Set<ChunkPos> out = VillageFootprint.claim(List.of(
                new PieceBox(0, 0, 15, 15), new PieceBox(80, 0, 95, 15)));
        assertEquals(rect(-1, -1, 6, 1), out);
        assertTrue(LandGeometry.connected(out));
    }

    @Test
    void resultIsOneComponentForScatteredBoxes() {
        Set<ChunkPos> out = VillageFootprint.claim(List.of(
                new PieceBox(0, 0, 15, 15),
                new PieceBox(160, 160, 175, 175),
                new PieceBox(-160, 32, -145, 47)));
        assertTrue(LandGeometry.connected(out));
        assertTrue(out.containsAll(Set.of(c(0, 0), c(10, 10), c(-10, 2))));
    }

    @Test
    void claimFromPoisMatchesBoxesOfOneBlock() {
        List<BlockPos> pois = List.of(new BlockPos(3, 64, 3), new BlockPos(85, 70, 5));
        assertEquals(
                VillageFootprint.claim(List.of(new PieceBox(3, 3, 3, 3), new PieceBox(85, 5, 85, 5))),
                VillageFootprint.claimFromPois(pois));
        assertEquals(rect(-1, -1, 6, 1), VillageFootprint.claimFromPois(pois));
    }

    @Test
    void claimFromPoisNegative() {
        Set<ChunkPos> out = VillageFootprint.claimFromPois(List.of(new BlockPos(-1, 64, -1)));
        assertEquals(rect(-2, -2, 0, 0), out);
        assertFalse(out.contains(c(1, 1)));
    }

    @Test
    void orderOfBoxesDoesNotMatter() {
        PieceBox a = new PieceBox(0, 0, 15, 15);
        PieceBox b = new PieceBox(112, 48, 127, 63);
        PieceBox d = new PieceBox(-64, -64, -49, -49);
        assertEquals(VillageFootprint.claim(List.of(a, b, d)), VillageFootprint.claim(List.of(d, b, a)));
    }
}
