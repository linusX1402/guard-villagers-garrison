package io.github.linusx1402.garrison.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.worldgen.HorsePens.MountedPen;
import io.github.linusx1402.garrison.worldgen.HorsePens.PieceRef;
import java.util.List;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.junit.jupiter.api.Test;

class HorsePensTest {
    private static final String H1 = "minecraft:village/common/animals/horses_1";
    private static final String H3 = "minecraft:village/common/animals/horses_3";
    private static final String PEN = "minecraft:village/plains/animal_pen_1";
    private static final String HOUSE = "minecraft:village/plains/houses/plains_small_house_1";

    private static final String CAMEL = "minecraft:village/desert/camel_spawn";
    private static final String YARD = "minecraft:village/desert/animal_pen_1";
    private static final String STABLE = "guardvillagersgarrison:village/desert/stable";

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

    @Test
    void camelPieceIdIsExact() {
        assertTrue(HorsePens.isCamelPiece(CAMEL));
        assertFalse(HorsePens.isCamelPiece("minecraft:village/desert/camel_spawn_2"));
        assertFalse(HorsePens.isCamelPiece("guardvillagersgarrison:village/desert/camel_spawn"));
        assertFalse(HorsePens.isCamelPiece("minecraft:village/desert/zombie/camel_spawn"));
        assertFalse(HorsePens.isCamelPiece(null));
        assertFalse(HorsePens.isHorsePiece(CAMEL));
    }

    @Test
    void camelPieceIsPickedWithItsYard() {
        BoundingBox yard = box(0, 0, 9, 9);
        List<PieceRef> pieces = List.of(new PieceRef(HOUSE, box(-9, -9, 30, 30)), new PieceRef(YARD, yard), new PieceRef(CAMEL, box(3, 3, 5, 5)));
        assertEquals(List.of(new MountedPen(MountKind.CAMEL, yard)), HorsePens.mountedPens(pieces, 1, true));
        // a piece without a yard stands for itself
        BoundingBox free = box(3, 3, 5, 5);
        assertEquals(List.of(new MountedPen(MountKind.CAMEL, free)), HorsePens.mountedPens(List.of(new PieceRef(CAMEL, free)), 1, true));
        assertEquals(HorsePens.mountedPens(pieces, 1, true), HorsePens.mountedPens(pieces, 1, true));
    }

    @Test
    void horsePensAreServedFirstAndTheCapIsShared() {
        BoundingBox horsePen = box(0, 0, 9, 9);
        BoundingBox yard = box(20, 20, 29, 29);
        List<PieceRef> pieces = List.of(new PieceRef(CAMEL, box(22, 22, 24, 24)), new PieceRef(YARD, yard), new PieceRef(PEN, horsePen),
                new PieceRef(H1, box(1, 1, 3, 3)));
        assertEquals(List.of(new MountedPen(MountKind.HORSE, horsePen)), HorsePens.mountedPens(pieces, 1, true));
        assertEquals(List.of(new MountedPen(MountKind.HORSE, horsePen), new MountedPen(MountKind.CAMEL, yard)), HorsePens.mountedPens(pieces, 2, true));
        assertEquals(2, HorsePens.mountedPens(pieces, 16, true).size());
        assertTrue(HorsePens.mountedPens(pieces, 0, true).isEmpty());
        // without a horse pen the camel yard is the first spawn
        assertEquals(List.of(new MountedPen(MountKind.CAMEL, yard)), HorsePens.mountedPens(pieces.subList(0, 2), 1, true));
    }

    @Test
    void camelYardPairComesNextToAGarrisonStableWhileThereIsRoom() {
        String desertStable = "guardvillagersgarrison:village/desert/stable";
        BoundingBox yard = box(0, 0, 9, 9);
        List<PieceRef> pieces = List.of(new PieceRef(YARD, yard), new PieceRef(CAMEL, box(3, 3, 5, 5)), new PieceRef(desertStable, box(20, 20, 34, 34)));
        assertTrue(HorsePens.hasGarrisonStable(pieces));
        assertEquals(1, HorsePens.desertStables(pieces));
        // the pair of the stable counts as one: limit 2 leaves room for the yard pair
        assertEquals(List.of(new MountedPen(MountKind.CAMEL, yard)), HorsePens.mountedPens(pieces, 2, true));
        assertEquals(List.of(new MountedPen(MountKind.CAMEL, yard)), HorsePens.mountedPens(pieces, 16, true));
        // guards of the stable on foot (stableGuardMounted off): no pair to count
        assertEquals(1, HorsePens.mountedPens(pieces, 1, false).size());
        // limit used up by the stable: no yard pair
        assertTrue(HorsePens.mountedPens(pieces, 1, true).isEmpty());
        assertTrue(HorsePens.mountedPens(pieces, 0, true).isEmpty());
        // a horse pen is served before the camel yard, and the stable still counts
        BoundingBox pen = box(40, 40, 49, 49);
        List<PieceRef> withHorse = List.of(new PieceRef(PEN, pen), new PieceRef(H1, box(41, 41, 43, 43)), new PieceRef(YARD, yard),
                new PieceRef(CAMEL, box(3, 3, 5, 5)), new PieceRef(desertStable, box(60, 60, 74, 74)));
        assertEquals(List.of(new MountedPen(MountKind.HORSE, pen)), HorsePens.mountedPens(withHorse, 2, true));
        assertEquals(List.of(new MountedPen(MountKind.HORSE, pen), new MountedPen(MountKind.CAMEL, yard)), HorsePens.mountedPens(withHorse, 3, true));
        assertFalse(HorsePens.hasGarrisonStable(List.of(new PieceRef(CAMEL, box(3, 3, 5, 5)), new PieceRef("guardvillagersgarrison:village/desert/barracks", box(9, 9, 12, 12)))));
    }

    @Test
    void severalCamelPiecesInOneYardGiveOnePair() {
        BoundingBox yard = box(0, 0, 9, 9);
        List<PieceRef> pieces = List.of(new PieceRef(YARD, yard), new PieceRef(CAMEL, box(1, 1, 2, 2)), new PieceRef(CAMEL, box(5, 5, 6, 6)));
        assertEquals(List.of(new MountedPen(MountKind.CAMEL, yard)), HorsePens.mountedPens(pieces, 5, true));
    }
}
