package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.RowFilter.Filter;
import io.github.linusx1402.garrison.model.GuardRole;
import org.junit.jupiter.api.Test;

class RowFilterTest {
    @Test
    void allPassesEverything() {
        assertTrue(RowFilter.matches(Filter.ALL, GuardRole.POST, 20, 20, "Ada", ""));
    }

    @Test
    void noDutyMeansUnassignedOrHome() {
        assertTrue(RowFilter.matches(Filter.NO_DUTY, GuardRole.UNASSIGNED, 20, 20, "Ada", ""));
        assertTrue(RowFilter.matches(Filter.NO_DUTY, GuardRole.HOME, 20, 20, "Ada", ""));
        assertFalse(RowFilter.matches(Filter.NO_DUTY, GuardRole.POST, 20, 20, "Ada", ""));
    }

    @Test
    void hurtIsBelowThreeQuartersOfTheMaximum() {
        assertTrue(RowFilter.matches(Filter.HURT, GuardRole.POST, 14, 20, "Ada", ""));
        assertFalse(RowFilter.matches(Filter.HURT, GuardRole.POST, 15, 20, "Ada", ""), "exactly 75% is not hurt");
        assertFalse(RowFilter.matches(Filter.HURT, GuardRole.POST, 20, 20, "Ada", ""));
        assertFalse(RowFilter.hurt(0, 0), "no maximum, no division");
    }

    @Test
    void searchIsACaseInsensitivePartOfTheNameAndCombinesWithTheFilter() {
        assertTrue(RowFilter.matches(Filter.ALL, GuardRole.POST, 20, 20, "Ada Smith", "  smi "));
        assertFalse(RowFilter.matches(Filter.ALL, GuardRole.POST, 20, 20, "Ada Smith", "bo"));
        assertFalse(RowFilter.matches(Filter.HURT, GuardRole.POST, 20, 20, "Ada Smith", "ada"));
        assertTrue(RowFilter.nameMatches("Ada", null));
    }
}
