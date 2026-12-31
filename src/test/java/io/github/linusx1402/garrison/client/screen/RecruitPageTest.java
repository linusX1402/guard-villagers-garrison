package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.screen.RecruitPage.Input;
import io.github.linusx1402.garrison.client.screen.RecruitPage.Mode;
import io.github.linusx1402.garrison.client.screen.RecruitPage.Rider;
import io.github.linusx1402.garrison.naming.GuardGender;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RecruitPageTest {
    private static Input recruit(int riders, int cost, int emeralds, int used, int cap, boolean offerOk) {
        List<Rider> list = riders == 1 ? List.of(new Rider("Ulf", 20, 20, null))
                : List.of(new Rider("Cedric", 20, 20, true), new Rider("Dara", 16, 20, false));
        return new Input(Mode.RECRUIT, Optional.empty(), list, Optional.empty(), GuardGender.NEUTRAL, cost, emeralds, used, cap, offerOk);
    }

    @Test
    void priceIsRedAndRecruitOffWhenUnpayable() {
        assertFalse(recruit(1, 6, 5, 2, 5, true).affordable());
        assertFalse(recruit(1, 6, 5, 2, 5, true).canConfirm());
        assertTrue(recruit(1, 6, 6, 2, 5, true).affordable());
        assertTrue(recruit(1, 6, 6, 2, 5, true).canConfirm());
        assertTrue(recruit(1, 0, 0, 2, 5, true).canConfirm());
    }

    @Test
    void refusedOfferNeverConfirms() {
        assertFalse(recruit(1, 6, 50, 5, 5, false).canConfirm());
    }

    @Test
    void slotLineForSingleAndPair() {
        Input single = recruit(1, 6, 14, 2, 5, true);
        assertEquals("2 / 5", single.slotsNow());
        assertEquals("3 / 5", single.slotsAfter());
        Input pair = recruit(2, 12, 16, 2, 5, true);
        assertTrue(pair.pair());
        assertEquals("2 / 5", pair.slotsNow());
        assertEquals("4 / 5", pair.slotsAfter());
    }

    @Test
    void dismissAlwaysConfirms() {
        Input in = new Input(Mode.DISMISS, Optional.empty(), List.of(new Rider("Ulf", 20, 20, null)), Optional.empty(), GuardGender.MALE,
                0, 0, 0, 0, false);
        assertTrue(in.canConfirm());
    }
}
