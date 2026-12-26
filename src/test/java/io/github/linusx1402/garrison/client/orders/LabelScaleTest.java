package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LabelScaleTest {
    @Test
    void closeLabelsKeepNormalSize() {
        assertEquals(1f, OrdersRenderer.labelScale(0));
        assertEquals(1f, OrdersRenderer.labelScale(8));
    }

    @Test
    void scaleGrowsWithDistanceAndIsCapped() {
        assertEquals(2f, OrdersRenderer.labelScale(16));
        assertEquals(3f, OrdersRenderer.labelScale(24));
        assertEquals(3f, OrdersRenderer.labelScale(64));
    }
}
