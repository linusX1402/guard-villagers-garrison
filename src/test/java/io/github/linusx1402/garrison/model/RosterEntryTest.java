package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class RosterEntryTest {
    private static RosterEntry entry(boolean mounted) {
        return new RosterEntry(new UUID(1, 2), "Hilde", Optional.of(new UUID(3, 4)), Optional.empty(), GuardRole.STAY,
                Optional.empty(), GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 2, 3)), 5L, 0L, false, false, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty(), mounted);
    }

    private static JsonObject encode(RosterEntry e) {
        return RosterEntry.CODEC.encodeStart(JsonOps.INSTANCE, e).getOrThrow().getAsJsonObject();
    }

    @Test
    void anOldEntryWithoutMountedReadsFalse() {
        JsonObject old = encode(entry(true));
        old.remove("mounted");
        assertFalse(RosterEntry.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow().mounted());
    }

    @Test
    void mountedSurvivesARoundTripAndTheWithHelpers() {
        RosterEntry back = RosterEntry.CODEC.parse(JsonOps.INSTANCE, encode(entry(true))).getOrThrow();
        assertEquals(entry(true), back);
        assertTrue(back.withoutDuty().mounted());
        assertTrue(back.withoutSettlement().mounted());
        assertTrue(back.withSeen(back.lastPos(), 9L).mounted());
    }
}
