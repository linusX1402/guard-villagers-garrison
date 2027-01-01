package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class HomeLayoutTest {
    private static final int PITCH = 22;

    private static void check(int w, int h, int tiles) {
        HomeLayout.Result r = HomeLayout.compute(w, h, tiles, PITCH);
        List<HomeLayout.Rect> all = r.all();
        String where = w + "x" + h + " tiles=" + tiles;
        assertEquals(tiles, r.tiles().size(), where);
        for (HomeLayout.Rect a : all) assertTrue(a.within(w, h), where + " outside: " + a);
        for (int i = 0; i < all.size(); i++) {
            for (int j = i + 1; j < all.size(); j++) {
                assertTrue(!all.get(i).intersects(all.get(j)), where + " overlap: " + all.get(i) + " / " + all.get(j));
            }
        }
    }

    @Test
    void smallestWindowFits() {
        // Panel 312x232 gives about 300x192 of content.
        check(300, 192, 6);
        check(300, 192, 7);
        HomeLayout.Result r = HomeLayout.compute(300, 192, 7, PITCH);
        assertTrue(r.map().h() >= HomeLayout.PREFERRED_MAP_H, "map " + r.map());
        assertNotNull(r.activity());
        assertTrue(r.activityRows() >= 2, "rows " + r.activityRows());
    }

    @Test
    void largeWindowFits() {
        check(328, 222, 6);
        check(328, 222, 7);
        check(700, 700, 7);
        assertEquals(3, HomeLayout.compute(328, 222, 7, PITCH).activityRows());
    }

    @Test
    void gridLooksComplete() {
        HomeLayout.Result seven = HomeLayout.compute(300, 192, 7, PITCH);
        HomeLayout.Rect last = seven.tiles().get(6);
        HomeLayout.Rect first = seven.tiles().get(0);
        HomeLayout.Rect second = seven.tiles().get(1);
        assertEquals(second.right(), last.right(), "odd last tile spans both columns");
        assertEquals(first.x(), last.x());
        HomeLayout.Result six = HomeLayout.compute(300, 192, 6, PITCH);
        assertEquals(six.tiles().get(0).w() + HomeLayout.TILE_GAP + six.tiles().get(1).w(), six.tiles().get(4).w() + HomeLayout.TILE_GAP + six.tiles().get(5).w());
        assertEquals(six.tiles().get(1).right(), six.tiles().get(5).right());
    }

    @Test
    void shortContentDropsActivityBeforeShrinkingTheMapTooFar() {
        for (int h = 120; h <= 260; h += 7) {
            for (int w = 250; w <= 340; w += 15) {
                check(w, h, 7);
                check(w, h, 6);
            }
        }
    }
}
