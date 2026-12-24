package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.linusx1402.garrison.client.orders.PreviewBuilder;
import io.github.linusx1402.garrison.client.screen.TerritoryColours;
import org.junit.jupiter.api.Test;

/** The Garrison Orders scroll and the Personal Guards map draw the camp in one colour. */
class CampColourTest {
    @Test
    void scrollAndMapShareTheCampColour() {
        assertEquals(TerritoryColours.CAMP, PreviewBuilder.CAMP);
        // The map paints a territory with palette[index + base]; the camp is shown with base CAMP_INDEX and index 0.
        assertEquals(TerritoryColours.CAMP, TerritoryColours.of(TerritoryColours.CAMP_INDEX));
        assertEquals(TerritoryColours.CAMP & 0xFFFFFF, PreviewBuilder.CAMP_FILL & 0xFFFFFF);
    }
}
