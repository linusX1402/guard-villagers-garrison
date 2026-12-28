package io.github.linusx1402.garrison.client.screen.help;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HelpLayoutTest {
    @Test
    void emptyTextStillTakesOneLine() {
        assertEquals(10, HelpLayout.textHeight(0));
        assertEquals(30, HelpLayout.textHeight(3));
    }

    @Test
    void iconRowIsNeverShorterThanItsIcon() {
        assertEquals(16, HelpLayout.iconRowHeight(1, 0));
        assertEquals(20, HelpLayout.iconRowHeight(1, 1));
        assertEquals(40, HelpLayout.iconRowHeight(1, 3));
    }

    @Test
    void textWidthLeavesTheColumnAndGap() {
        assertEquals(100 - 16 - HelpLayout.COLUMN_GAP, HelpLayout.textWidth(100, 16));
        assertEquals(1, HelpLayout.textWidth(10, 40));
    }

    @Test
    void numberColumnGrowsWithTheCount() {
        assertEquals(6 + 2, HelpLayout.numberColumn(9, 6, 2));
        assertEquals(12 + 2, HelpLayout.numberColumn(10, 6, 2));
        assertEquals(6 + 2, HelpLayout.numberColumn(0, 6, 2));
    }

    @Test
    void keyColumnFitsTheWidestKeyButStaysUnderHalf() {
        assertEquals(30 + 2 * HelpLayout.CAP_PAD, HelpLayout.keyColumn(30, 200));
        assertEquals(100, HelpLayout.keyColumn(300, 200));
        assertTrue(HelpLayout.keyColumn(5, 4) > 0);
    }

    @Test
    void insetAddsPaddingOnEverySide() {
        assertEquals(12 + 40, HelpLayout.insetHeight(40));
        assertEquals(188, HelpLayout.insetInner(200));
        assertEquals(1, HelpLayout.insetInner(5));
    }

    @Test
    void cardHeightUsesTheTallerOfBookAndText() {
        assertEquals(HelpLayout.insetHeight(HelpLayout.CARD_ICON), HelpLayout.cardHeight(1, 0));
        assertEquals(HelpLayout.insetHeight(40 + 2 + 20), HelpLayout.cardHeight(4, 2));
    }

    @Test
    void rowHeightHonoursTheMinimum() {
        assertEquals(12, HelpLayout.rowHeight(1, HelpLayout.CAP_H));
        assertEquals(30, HelpLayout.rowHeight(3, HelpLayout.CAP_H));
    }
}
