package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class HomeLayoutTest {
    private static final int PITCH = 22;

    private static HomeLayout.Result check(int w, int h, int tiles, int entries) {
        HomeLayout.Result r = HomeLayout.compute(w, h, tiles, PITCH, entries);
        List<HomeLayout.Rect> all = r.all();
        String where = w + "x" + h + " tiles=" + tiles + " entries=" + entries;
        assertEquals(tiles, r.tiles().size(), where);
        for (HomeLayout.Rect a : all) assertTrue(a.within(w, h), where + " outside: " + a);
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                assertTrue(!all.get(i).intersects(all.get(j)), where + " overlap: " + all.get(i) + " / " + all.get(j));
            }
        }
        return r;
    }

    @Test
    void manySizesFit() {
        for (int h = 170; h <= 310; h += 7) {
            for (int w = 280; w <= 398; w += 9) {
                for (int tiles : new int[] {6, 7}) {
                    for (int entries : new int[] {0, 1, 3, 20}) check(w, h, tiles, entries);
                }
            }
        }
    }

    @Test
    void veryShortBoxesStillFit() {
        for (int h = 125; h < 170; h += 5) {
            for (int w : new int[] {280, 340, 398}) {
                check(w, h, 7, 0);
                check(w, h, 7, 20);
            }
        }
    }

    @Test
    void smallestWindowKeepsGroupsAndActivity() {
        HomeLayout.Result r = check(300, 192, 7, 10);
        assertNotNull(r.settlementHead());
        assertNotNull(r.standingHead());
        assertNotNull(r.next());
        assertTrue(r.map().h() >= HomeLayout.PREFERRED_MAP_H, "map " + r.map());
        assertNotNull(r.activity());
        assertTrue(r.activityRows() >= 2, "rows " + r.activityRows());
        // The two groups are clearly apart.
        assertTrue(r.standingHead().y() - r.bars().get(1).bottom() >= HomeLayout.GAP);
        assertTrue(r.settlementHead().y() - r.kind().bottom() >= HomeLayout.GAP - 2);
        // Bars have air between them.
        assertTrue(r.bars().get(1).y() - r.bars().get(0).bottom() >= 2);
    }

    @Test
    void spareHeightIsUsed() {
        HomeLayout.Result r = check(398, 310, 7, 20);
        // Left: the map takes the spare height, up to its cap.
        assertTrue(r.map().h() >= 150, "map " + r.map());
        assertTrue(r.map().h() <= r.map().w() * 4 / 3 + 1);
        assertTrue(r.next().bottom() >= 310 - 2 * HomeLayout.LINE_PITCH || r.map().h() >= r.map().w() * 4 / 3, "left column bottom " + r.next());
        // Right: tiles may grow to 34, the activity block fills the rest.
        assertTrue(r.tiles().get(0).h() >= HomeLayout.PREFERRED_TILE_H && r.tiles().get(0).h() <= HomeLayout.MAX_TILE_H, "tile " + r.tiles().get(0));
        assertNotNull(r.activity());
        assertTrue(r.activity().bottom() > 310 - 2 * PITCH, "activity " + r.activity());
        assertTrue(r.activityRows() >= 5, "rows " + r.activityRows());
        // The activity block is only as wide as the right column.
        assertEquals(r.tiles().get(0).x(), r.activity().x());
        assertEquals(398, r.activity().right());
    }

    @Test
    void fewEntriesGetFewRows() {
        assertEquals(2, check(340, 260, 7, 2).activityRows());
        HomeLayout.Result empty = check(340, 260, 7, 0);
        assertEquals(0, empty.activityRows());
        assertNotNull(empty.activity());
    }

    @Test
    void shortBoxDropsHeadingsThenNextStep() {
        HomeLayout.Result mid = check(300, 150, 7, 5);
        assertNull(mid.standingHead());
        assertNotNull(mid.next());
        HomeLayout.Result tiny = check(300, 128, 7, 5);
        assertNull(tiny.next());
    }

    @Test
    void gridLooksComplete() {
        HomeLayout.Result seven = HomeLayout.compute(300, 192, 7, PITCH, 3);
        HomeLayout.Rect last = seven.tiles().get(6);
        HomeLayout.Rect first = seven.tiles().get(0);
        HomeLayout.Rect second = seven.tiles().get(1);
        assertEquals(second.right(), last.right(), "odd last tile spans both columns");
        assertEquals(first.x(), last.x());
        HomeLayout.Result six = HomeLayout.compute(300, 192, 6, PITCH, 3);
        assertEquals(six.tiles().get(0).w() + HomeLayout.TILE_GAP + six.tiles().get(1).w(), six.tiles().get(4).w() + HomeLayout.TILE_GAP + six.tiles().get(5).w());
        assertEquals(six.tiles().get(1).right(), six.tiles().get(5).right());
    }
}
