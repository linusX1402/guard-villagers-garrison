package io.github.linusx1402.garrison.rules;

import static io.github.linusx1402.garrison.rules.CommandKind.FULL;
import static io.github.linusx1402.garrison.rules.CommandKind.SIMPLE;
import static org.junit.jupiter.api.Assertions.*;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CommandPolicyTest {
    static final UUID ME = UUID.randomUUID(), OTHER = UUID.randomUUID();

    @Test void ownWithoutRank() {
        assertTrue(CommandPolicy.mayCommand(SIMPLE, ME, false, Optional.of(ME), false));
        assertFalse(CommandPolicy.mayCommand(FULL, ME, false, Optional.of(ME), false));
    }

    @Test void ownWithRank() {
        assertTrue(CommandPolicy.mayCommand(SIMPLE, ME, true, Optional.of(ME), false));
        assertTrue(CommandPolicy.mayCommand(FULL, ME, true, Optional.of(ME), false));
    }

    @Test void unclaimed() {
        for (CommandKind k : CommandKind.values()) {
            assertFalse(CommandPolicy.mayCommand(k, ME, false, Optional.empty(), false));
            assertFalse(CommandPolicy.mayCommand(k, ME, false, Optional.empty(), true));
            assertTrue(CommandPolicy.mayCommand(k, ME, true, Optional.empty(), false));
        }
    }

    @Test void anotherPlayersGuard() {
        for (CommandKind k : CommandKind.values()) {
            assertFalse(CommandPolicy.mayCommand(k, ME, true, Optional.of(OTHER), false));
            assertTrue(CommandPolicy.mayCommand(k, ME, true, Optional.of(OTHER), true));
            assertFalse(CommandPolicy.mayCommand(k, ME, false, Optional.of(OTHER), true), "trust without rank gives nothing");
            assertFalse(CommandPolicy.mayCommand(k, ME, false, Optional.of(OTHER), false));
        }
    }

    @Test void territoryEditing() {
        assertTrue(CommandPolicy.mayEditTerritory(ME, true, ME, false));
        assertTrue(CommandPolicy.mayEditTerritory(ME, true, OTHER, true));
        assertFalse(CommandPolicy.mayEditTerritory(ME, true, OTHER, false));
        assertFalse(CommandPolicy.mayEditTerritory(ME, false, ME, true));
        assertFalse(CommandPolicy.mayEditTerritory(ME, false, OTHER, true));
    }

    @Test void rankEarning() {
        assertTrue(CommandPolicy.mayEarnRank(100, 100, true, 0, 25));
        assertTrue(CommandPolicy.mayEarnRank(100, 100, false, 25, 25));
        assertFalse(CommandPolicy.mayEarnRank(99.9, 100, true, 99, 25));
        assertFalse(CommandPolicy.mayEarnRank(500, 100, false, 24, 25));
    }
}
