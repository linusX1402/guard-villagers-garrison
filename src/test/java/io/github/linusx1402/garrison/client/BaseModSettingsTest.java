package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BaseModSettingsTest {
    @Test
    void entryShownOnlyWhenBaseModLoaded() {
        assertTrue(BaseModSettings.shouldShow(true));
        assertFalse(BaseModSettings.shouldShow(false));
    }

    @Test
    void baseModIdIsGuardVillagers() {
        assertEquals("guardvillagers", BaseModSettings.BASE_MOD_ID);
    }
}
