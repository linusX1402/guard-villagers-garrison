package io.github.linusx1402.garrison.naming;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.serialization.JsonOps;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GuardGenderTest {
    @Test
    void storedChoiceWinsOverTheName() {
        String female = GuardNames.firstNames().stream().filter(n -> GuardNames.genderOf(n) == GuardGender.FEMALE).findFirst().orElseThrow();
        assertEquals(GuardGender.MALE, GuardGender.resolve(Optional.of(GuardGender.MALE), female));
        // They is a choice, not "unknown": it is kept even if the name would give a gender.
        assertEquals(GuardGender.NEUTRAL, GuardGender.resolve(Optional.of(GuardGender.NEUTRAL), female));
    }

    @Test
    void missingValueIsDerivedFromTheName() {
        String female = GuardNames.firstNames().stream().filter(n -> GuardNames.genderOf(n) == GuardGender.FEMALE).findFirst().orElseThrow();
        assertEquals(GuardGender.FEMALE, GuardGender.resolve(Optional.empty(), female + " the Grim"));
        assertEquals(GuardGender.NEUTRAL, GuardGender.resolve(Optional.empty(), "Zzzz Unknown"));
        assertEquals(GuardGender.NEUTRAL, GuardGender.resolve(Optional.empty(), null));
    }

    @Test
    void codecRoundTripsEveryValueAndRejectsJunk() {
        for (GuardGender g : GuardGender.values()) {
            var json = GuardGender.CODEC.encodeStart(JsonOps.INSTANCE, g).getOrThrow();
            assertEquals(g, GuardGender.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
        }
        assertTrue(GuardGender.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonPrimitive("robot")).result().isEmpty());
    }
}
