package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class NamesTest {
    @Test
    void ordinaryNamesStay() {
        for (String name : new String[]{"North \"Old\" Gate", "Östergötland", "Северные ворота", "北の門", "שער הצפון", "उत्तरी द्वार",
                "ประตูเหนือ", "Cổng Bắc", "Gate #2, east", "\uD83D\uDEE1 Wall"}) {
            assertEquals(name, Names.clean(name));
            assertEquals(Names.key(name), Names.key(Names.clean(name)));
        }
        assertNotEquals(Names.key("Gate"), Names.key("gate"));
        assertNotEquals(Names.key("Gate 1"), Names.key("Gate 2"));
    }

    @Test
    void hiddenCharactersGo() {
        for (String hidden : new String[]{"\u200b", "\u200c", "\u200d", "\u200e", "\u202e", "\u2066", "\u2069", "\ufeff", "\u00ad",
                "\u2060", "\u034f", "\u3164", "\ufe0f", "\u180e", "\u00a7", "\u0007", "\uDB40\uDC41", "\uD83D"}) {
            assertEquals("Gate", Names.clean("Ga" + hidden + "te"), Integer.toHexString(hidden.codePointAt(0)));
            assertEquals("", Names.clean(hidden));
        }
    }

    @Test
    void spacesAndShapeVariantsCountAsTheSameName() {
        assertEquals("Old Gate", Names.clean(" \u00a0Old \u2003\u3000 Gate\u00a0"));
        assertEquals(Names.key("Gate"), Names.key("\uff27\uff41\uff54\uff45"));
        assertEquals(Names.key("Caf\u00e9"), Names.key("Cafe\u0301"));
    }

    @Test
    void defaultNamesSkipWhatBlankNamesAreShownAs() {
        assertEquals("Post 3", Names.lowestFreeShown("Post", java.util.List.of("", "")));
        assertEquals("Post 2", Names.lowestFreeShown("Post", java.util.List.of("", "Gate")));
        assertEquals("Route 2", Names.lowestFreeShown("Route", java.util.List.of("Route 1")));
    }

    @Test
    void defaultNumbersFillTheLowestGap() {
        assertEquals("Post 1", Names.lowestFree("Post", java.util.List.of()));
        assertEquals("Post 2", Names.lowestFree("Post", java.util.List.of("Post 1", "Gate")));
        assertEquals("Post 1", Names.lowestFree("Post", java.util.List.of("Post 2", "Post 3")));
        assertEquals("Route 3", Names.lowestFree("Route", java.util.List.of("Route 1", "Route 2", "Post 3")));
    }
}
