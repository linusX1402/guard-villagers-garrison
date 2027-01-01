package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.network.GuardVitalsPayload.EffectView;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class LiveVitalsTest {
    private static final Identifier A = Identifier.withDefaultNamespace("strength");
    private static final Identifier B = Identifier.fromNamespaceAndPath("othermod", "unknown");

    @Test
    void reduceCountsDownKeepsInfiniteAndDropsExpired() {
        List<EffectView> in = List.of(new EffectView(A, 1, 100), new EffectView(B, 0, -1), new EffectView(A, 0, 30));
        assertEquals(List.of(new EffectView(A, 1, 40), new EffectView(B, 0, -1)), LiveVitals.reduce(in, 60));
        assertEquals(in, LiveVitals.reduce(in, 0));
        assertEquals(List.of(new EffectView(B, 0, -1)), LiveVitals.reduce(in, 5000));
    }
}
