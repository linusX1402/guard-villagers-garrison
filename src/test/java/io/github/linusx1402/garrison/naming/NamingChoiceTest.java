package io.github.linusx1402.garrison.naming;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class NamingChoiceTest {
    @Test
    void settlementStyleWins() {
        assertEquals(NameStyle.ARABIC, NamingChoice.styleFor(Optional.of(NameStyle.ARABIC), NameStyle.NORTHERN));
    }

    @Test
    void biomeStyleWithoutSettlement() {
        assertEquals(NameStyle.AFRICAN, NamingChoice.styleFor(Optional.empty(), NameStyle.AFRICAN));
    }
}
