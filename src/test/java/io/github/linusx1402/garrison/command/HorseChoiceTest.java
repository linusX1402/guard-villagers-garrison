package io.github.linusx1402.garrison.command;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import io.github.linusx1402.garrison.command.HorseChoice.Candidate;
import io.github.linusx1402.garrison.command.HorseChoice.Exclusion;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HorseChoiceTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();
    private static final double R = 16;

    private static Candidate horse(UUID id, double distance, boolean linked, Exclusion exclusion) {
        return new Candidate(id, distance, linked, exclusion);
    }

    @Test void nearestEligibleWins() {
        var choice = HorseChoice.choose(List.of(horse(A, 9, false, null), horse(B, 3, false, null), horse(C, 6, false, null)), R);
        assertEquals(B, choice.horse().orElseThrow());
    }

    @Test void ownLinkedHorseWinsOverANearerOne() {
        var choice = HorseChoice.choose(List.of(horse(A, 2, false, null), horse(B, 12, true, null)), R);
        assertEquals(B, choice.horse().orElseThrow());
    }

    @Test void ownLinkedHorseThatIsExcludedDoesNotCount() {
        var choice = HorseChoice.choose(List.of(horse(A, 8, false, null), horse(B, 1, true, Exclusion.RIDDEN)), R);
        assertEquals(A, choice.horse().orElseThrow());
    }

    @Test void aFreeMountWinsOverANearerBackSeat() {
        var back = new HorseChoice.Candidate(A, 2, false, null, true);
        assertEquals(B, HorseChoice.choose(List.of(back, horse(B, 9, false, null)), R).horse().orElseThrow());
        assertEquals(A, HorseChoice.choose(List.of(back), R).horse().orElseThrow(), "a back seat is better than nothing");
    }

    @Test void backSeatNeedsATwoSeaterWithOneGuardOrThePlayer() {
        var camel = io.github.linusx1402.garrison.rules.MountKind.CAMEL;
        assertTrue(HorseChoice.backSeatOpen(camel, 1, true, false));
        assertTrue(HorseChoice.backSeatOpen(camel, 1, false, true));
        assertEquals(false, HorseChoice.backSeatOpen(camel, 1, false, false), "another player or mob in front");
        assertEquals(false, HorseChoice.backSeatOpen(camel, 0, false, false), "nobody in front: the front seat");
        assertEquals(false, HorseChoice.backSeatOpen(camel, 2, true, false), "full");
        assertEquals(false, HorseChoice.backSeatOpen(io.github.linusx1402.garrison.rules.MountKind.HORSE, 1, true, false));
    }

    @Test void everyExclusionRefusesAsNotUsable() {
        for (Exclusion e : Exclusion.values()) {
            var choice = HorseChoice.choose(List.of(horse(A, 2, true, e)), R);
            assertTrue(choice.horse().isEmpty(), e.name());
            assertEquals("horse_not_usable", choice.refusal(), e.name());
        }
    }

    @Test void nothingInRangeIsNoHorseNearby() {
        assertEquals("no_horse_nearby", HorseChoice.choose(List.of(), R).refusal());
        var far = HorseChoice.choose(List.of(horse(A, R + 0.5, true, null)), R);
        assertTrue(far.horse().isEmpty());
        assertEquals("no_horse_nearby", far.refusal(), "an eligible horse out of range does not count");
    }

    @Test void horseOnTheEdgeCounts() {
        assertEquals(A, HorseChoice.choose(List.of(horse(A, R, false, null)), R).horse().orElseThrow());
    }

    @Test void everyExclusionHasItsOwnText() throws Exception {
        try (var in = getClass().getResourceAsStream("/assets/guardvillagersgarrison/lang/en_us.json")) {
            var lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            var keys = new HashSet<String>();
            for (Exclusion e : Exclusion.values()) {
                assertTrue(keys.add(e.refusal()), e.name());
                assertTrue(lang.has("message.guardvillagersgarrison.order." + e.refusal()), e.name());
            }
        }
    }

    @Test void farUsableHorseDoesNotHideNearUnusableOne() {
        var choice = HorseChoice.choose(List.of(horse(A, 3, false, Exclusion.NOT_SADDLED), horse(B, R + 5, false, null)), R);
        assertEquals("horse_not_usable", choice.refusal());
    }
}
