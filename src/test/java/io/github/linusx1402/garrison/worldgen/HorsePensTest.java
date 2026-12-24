package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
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
    void pickTakesFirstHorsePiecesInListOrder() {
        BoundingBox a = box(0, 0, 3, 3);
        BoundingBox b = box(20, 20, 23, 23);
        List<PieceRef> pieces = List.of(new PieceRef(HOUSE, box(-5, -5, 40, 40)), new PieceRef(H3, a), new PieceRef(PEN, box(10, 10, 15, 15)),
                new PieceRef(H1, b));
        assertEquals(List.of(a), HorsePens.pick(pieces, 1));
        assertEquals(List.of(a, b), HorsePens.pick(pieces, 2));
        assertEquals(List.of(a, b), HorsePens.pick(pieces, 5));
        assertTrue(HorsePens.pick(pieces, 0).isEmpty());
        assertTrue(HorsePens.pick(pieces, -1).isEmpty());
        assertTrue(HorsePens.pick(List.of(new PieceRef(HOUSE, a)), 1).isEmpty());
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
        assertEquals(HorsePens.pick(pieces, 1), HorsePens.pick(pieces, 1));
        assertEquals(HorsePens.penFor(pieces, box(0, 0, 3, 3)), HorsePens.penFor(pieces, box(0, 0, 3, 3)));
    }

    @Test
    void pieceContextNestsAndRestores() {
        assertNull(PieceContext.current());
        List<PieceRef> outer = List.of(new PieceRef(H1, box(0, 0, 1, 1)));
        List<PieceRef> inner = List.of();
        PieceContext.enter(outer);
        assertSame(outer, PieceContext.current());
        PieceContext.enter(inner);
        assertSame(inner, PieceContext.current());
        PieceContext.exit();
        assertSame(outer, PieceContext.current());
        PieceContext.exit();
        assertNull(PieceContext.current());
    }
}
