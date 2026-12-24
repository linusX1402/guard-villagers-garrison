package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlaceOrderTest {
    private static List<String> sorted(String... names) {
        List<String> l = new ArrayList<>(List.of(names));
        l.sort(PlaceOrder.INSTANCE);
        return l;
    }

    @Test
    void numbersAreNatural() {
        assertEquals(List.of("Post 2", "Post 10", "Post 100"), sorted("Post 100", "Post 10", "Post 2"));
    }

    @Test
    void caseIsIgnored() {
        assertEquals(List.of("apple", "Banana", "cherry"), sorted("cherry", "Banana", "apple"));
    }

    @Test
    void prefixComesFirst() {
        assertEquals(List.of("Gate", "Gate 2", "Gatehouse"), sorted("Gatehouse", "Gate 2", "Gate"));
    }

    @Test
    void sameNamesInOtherCaseKeepAFixedOrder() {
        assertTrue(PlaceOrder.INSTANCE.compare("gate", "Gate") != 0);
        assertEquals(PlaceOrder.INSTANCE.compare("gate", "Gate"), -PlaceOrder.INSTANCE.compare("Gate", "gate"));
    }

    @Test
    void leadingZerosAndHugeNumbersDoNotBreak() {
        assertEquals(List.of("a2", "a03", "a10", "a99999999999999999999"), sorted("a99999999999999999999", "a10", "a03", "a2"));
    }
}
