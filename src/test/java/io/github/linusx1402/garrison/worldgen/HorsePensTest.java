package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.worldgen.HorsePens.PieceRef;
import java.util.List;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

class HorsePensTest {
    private static final String H1 = "minecraft:village/common/animals/horses_1";
    private static final String H3 = "minecraft:village/common/animals/horses_3";
    private static final String PEN = "minecraft:village/plains/animal_pen_1";
    private static final String HOUSE = "minecraft:village/plains/houses/plains_small_house_1";

    private static BoundingBox box(int x0, int z0, int x1, int z1) {
        return new BoundingBox(x0, 60, z0, x1, 70, z1);
    }

    @Test
    void horsePieceIds() {
        for (int n = 1; n <= 5; n++) assertTrue(HorsePens.isHorsePiece("minecraft:village/common/animals/horses_" + n));
        assertFalse(HorsePens.isHorsePiece("minecraft:village/common/animals/horses_6"));
        assertFalse(HorsePens.isHorsePiece("minecraft:village/common/animals/horses_0"));
        assertFalse(HorsePens.isHorsePiece("minecraft:village/common/animals/cows_1"));
        assertFalse(HorsePens.isHorsePiece("other:village/common/animals/horses_1"));
        assertFalse(HorsePens.isHorsePiece("minecraft:village/common/animals/horses_1x"));
        assertFalse(HorsePens.isHorsePiece(null));
    }

    @Test
    void pensAreDistinctAndLimited() {
        BoundingBox penA = box(0, 0, 9, 9);
        BoundingBox penB = box(20, 20, 29, 29);
        List<PieceRef> pieces = List.of(new PieceRef(HOUSE, box(-5, -5, 40, 40)), new PieceRef(PEN, penA), new PieceRef(H1, box(1, 1, 3, 3)),
                new PieceRef(H3, box(5, 5, 7, 7)), new PieceRef(PEN, penB), new PieceRef(H1, box(22, 22, 24, 24)));
        assertEquals(List.of(penA), HorsePens.pens(pieces, 1));
        assertEquals(List.of(penA, penB), HorsePens.pens(pieces, 2));
        assertEquals(List.of(penA, penB), HorsePens.pens(pieces, 5));
        assertTrue(HorsePens.pens(pieces, 0).isEmpty());
        assertTrue(HorsePens.pens(pieces, -1).isEmpty());
        assertTrue(HorsePens.pens(List.of(new PieceRef(HOUSE, penA)), 1).isEmpty());
    }

    @Test
    void horsePieceWithoutPenStandsForItself() {
        BoundingBox free = box(0, 0, 3, 3);
        assertEquals(List.of(free), HorsePens.pens(List.of(new PieceRef(H1, free)), 1));
    }

    @Test
    void openGroundIsStreetsAndTownCentresOnly() {
        BoundingBox street = box(0, 0, 3, 3);
        BoundingBox centre = box(10, 10, 13, 13);
        List<PieceRef> pieces = List.of(new PieceRef("minecraft:village/plains/streets/straight_01", street),
                new PieceRef(HOUSE, box(20, 20, 23, 23)), new PieceRef(PEN, box(30, 30, 33, 33)), new PieceRef(H1, box(40, 40, 43, 43)),
                new PieceRef("minecraft:village/plains/terminators/terminator_01", box(50, 50, 53, 53)), new PieceRef(null, box(60, 60, 63, 63)),
                new PieceRef("minecraft:village/plains/town_centers/plains_fountain_01", centre));
        assertEquals(List.of(street, centre), HorsePens.openGround(pieces));
    }

    @Test
    void penIsSmallestEnclosingNonHorsePiece() {
        BoundingBox horse = box(5, 5, 7, 7);
        BoundingBox pen = box(3, 3, 9, 9);
        BoundingBox big = box(0, 0, 30, 30);
        List<PieceRef> pieces = List.of(new PieceRef(HOUSE, big), new PieceRef(PEN, pen), new PieceRef(H1, horse));
        assertEquals(pen, HorsePens.penFor(pieces, horse).orElseThrow());
    }

    @Test
    void penIgnoresHorsePiecesAndNonEnclosingBoxes() {
        BoundingBox horse = box(5, 5, 7, 7);
        List<PieceRef> none = List.of(new PieceRef(H1, horse), new PieceRef(H3, box(4, 4, 8, 8)), new PieceRef(PEN, box(6, 6, 20, 20)));
        assertTrue(HorsePens.penFor(none, horse).isEmpty());
        assertTrue(HorsePens.penFor(List.of(), horse).isEmpty());
    }

    @Test
    void zombieVillageDetection() {
        assertTrue(HorsePens.zombieVillage(List.of(new PieceRef(HOUSE, box(0, 0, 1, 1)),
                new PieceRef("minecraft:village/plains/zombie/houses/plains_small_house_1", box(2, 2, 3, 3)))));
        assertFalse(HorsePens.zombieVillage(List.of(new PieceRef(HOUSE, box(0, 0, 1, 1)), new PieceRef(null, box(2, 2, 3, 3)))));
        assertFalse(HorsePens.zombieVillage(List.of()));
    }

    @Test
    void deterministicForSameList() {
        List<PieceRef> pieces = List.of(new PieceRef(H3, box(0, 0, 3, 3)), new PieceRef(PEN, box(-1, -1, 4, 4)), new PieceRef(H1, box(9, 9, 12, 12)));
        assertEquals(HorsePens.pens(pieces, 1), HorsePens.pens(pieces, 1));
        assertEquals(HorsePens.penFor(pieces, box(0, 0, 3, 3)), HorsePens.penFor(pieces, box(0, 0, 3, 3)));
    }

    @Test
    void stableSpawnPiecesAreNoHorsePieces() {
        String mod = "guardvillagersgarrison:village/common/";
        for (String name : List.of("spawn/horse", "spawn/mounted_guard", "horses", "horses_fallback", "mounted_guards",
                "mounted_guards_fallback")) {
            assertFalse(HorsePens.isHorsePiece(mod + name), name);
        }
    }

    @Test
    void stableAloneGivesNoVillageMountedGuard() {
        List<PieceRef> pieces = List.of(new PieceRef("guardvillagersgarrison:village/plains/stable", box(0, 0, 9, 9)),
                new PieceRef("guardvillagersgarrison:village/common/spawn/horse", box(2, 2, 2, 2)),
                new PieceRef("guardvillagersgarrison:village/common/spawn/mounted_guard", box(4, 4, 4, 4)));
        assertTrue(HorsePens.pens(pieces, 5).isEmpty());
    }
}
