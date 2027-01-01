package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ScrollIntentTest {
    @Test
    void aRedrawKeepsTheOffset() {
        ScrollIntent s = new ScrollIntent();
        s.apply(200);
        s.scrollBy(120);
        assertEquals(120, s.apply(200));
        assertEquals(120, s.apply(200)); // a click redraws the same page
    }

    @Test
    void aShorterPageInBetweenDoesNotCutTheOffsetForGood() {
        ScrollIntent s = new ScrollIntent();
        s.apply(200);
        s.scrollBy(150);
        s.apply(200);
        assertEquals(40, s.apply(40)); // a moment with less to scroll
        assertEquals(150, s.apply(200)); // the page is long again
    }

    @Test
    void scrollingStartsFromWhatIsShown() {
        ScrollIntent s = new ScrollIntent();
        s.scrollBy(500);
        assertEquals(30, s.apply(30));
        s.scrollBy(-10);
        assertEquals(20, s.apply(30));
    }

    @Test
    void aChangeOfPageStartsAtTheTop() {
        ScrollIntent s = new ScrollIntent();
        s.scrollBy(80);
        s.apply(200);
        s.reset();
        assertEquals(0, s.apply(200));
    }

    @Test
    void aReopenedScreenForTheSameThingGetsTheOffsetBack() {
        ScrollIntent old = new ScrollIntent();
        old.scrollBy(90);
        old.apply(200);
        old.remember("guard:7", 1000);
        ScrollIntent again = new ScrollIntent();
        again.recall("guard:7", 1500);
        assertEquals(90, again.apply(200));
        ScrollIntent other = new ScrollIntent();
        other.recall("guard:8", 1500);
        assertEquals(0, other.apply(200));
        ScrollIntent late = new ScrollIntent();
        late.recall("guard:7", 1000 + ScrollIntent.REMEMBER_MS + 1);
        assertEquals(0, late.apply(200));
        ScrollIntent.forgetRemembered();
    }
}
