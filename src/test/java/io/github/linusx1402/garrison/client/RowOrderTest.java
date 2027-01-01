package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RowOrderTest {
    private static List<String> sorted(String... names) {
        List<String> out = new ArrayList<>(List.of(names));
        out.sort(RowOrder.COMPARATOR);
        return out;
    }

    @Test
    void ignoresCase() {
        assertEquals(List.of("adnan", "Bo", "Cyra"), sorted("Cyra", "adnan", "Bo"));
    }

    @Test
    void unnamedGuardsSortByNumber() {
        assertEquals(List.of("Guard 2", "Guard 12", "Guard 100"), sorted("Guard 100", "Guard 12", "Guard 2"));
    }
}
