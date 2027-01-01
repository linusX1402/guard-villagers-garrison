package io.github.linusx1402.garrison.client.screen.preview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.MountKind;
import java.util.List;
import org.junit.jupiter.api.Test;

class PreviewLayoutTest {
    @Test
    void horseHasOneRiderOnTheMountAxis() {
        List<PreviewLayout.Box> boxes = PreviewLayout.boxes(MountKind.HORSE, 1, 1.1F, 0.0F, 1.6F, 1.95F);
        assertEquals(2, boxes.size());
        assertEquals(0.0F, boxes.get(1).z());
        assertEquals(1.1F, boxes.get(1).y(), 1e-6);
    }

    @Test
    void camelFrontRiderIsAheadOfTheBackRider() {
        List<PreviewLayout.Box> boxes = PreviewLayout.boxes(MountKind.CAMEL, 2, 2.0F, 0.0F, 2.375F, 1.95F);
        assertEquals(3, boxes.size());
        assertTrue(boxes.get(1).z() > 0.0F, "front rider forward");
        assertTrue(boxes.get(2).z() < 0.0F, "back rider behind");
        assertTrue(boxes.get(1).z() > boxes.get(2).z());
    }

    @Test
    void riderCountFollowsSeatsAndPartner() {
        assertEquals(1, PreviewLayout.riderCount(MountKind.HORSE, true));
        assertEquals(1, PreviewLayout.riderCount(MountKind.CAMEL, false));
        assertEquals(2, PreviewLayout.riderCount(MountKind.CAMEL, true));
    }

    @Test
    void boundsAreNeverZeroEvenForEmptyOrTinyInput() {
        PreviewLayout.Fit empty = PreviewLayout.fit(List.of(), 0, 0);
        assertTrue(empty.scale() > 0 && empty.width() > 0 && empty.height() > 0);
        PreviewLayout.Fit tiny = PreviewLayout.fit(List.of(new PreviewLayout.Box(0, 0, 0, 0, 0)), 1, 1);
        assertTrue(tiny.scale() > 0 && tiny.width() > 0 && tiny.height() > 0);
    }

    @Test
    void groupIsTallerThanTheMountAndScaleShrinks() {
        PreviewLayout.Fit mountOnly = PreviewLayout.fit(List.of(new PreviewLayout.Box(0, 0, 0, 1.0F, 1.6F)), 100, 100);
        PreviewLayout.Fit horse = PreviewLayout.fit(PreviewLayout.boxes(MountKind.HORSE, 1, 1.1F, 0.0F, 1.6F, 1.95F), 100, 100);
        assertTrue(horse.height() > mountOnly.height());
        assertTrue(horse.scale() < mountOnly.scale());
    }

    @Test
    void camelPairFitsNarrowWidgetByWidth() {
        List<PreviewLayout.Box> camel = PreviewLayout.boxes(MountKind.CAMEL, 2, 2.0F, 0.0F, 2.375F, 1.95F);
        PreviewLayout.Fit narrow = PreviewLayout.fit(camel, 46, 200);
        PreviewLayout.Fit wide = PreviewLayout.fit(camel, 130, 200);
        assertTrue(narrow.scale() < wide.scale(), "limited by width when narrow");
        assertTrue(wide.scale() > 0);
        // the group's middle is above the feet and below the top
        assertTrue(wide.centreY() > 0.0F && wide.centreY() < wide.height());
    }

    @Test
    void scaleGrowsWithTheWidget() {
        List<PreviewLayout.Box> horse = PreviewLayout.boxes(MountKind.HORSE, 1, 1.1F, 0.0F, 1.6F, 1.95F);
        assertTrue(PreviewLayout.fit(horse, 130, 160).scale() > PreviewLayout.fit(horse, 46, 80).scale());
    }
}
