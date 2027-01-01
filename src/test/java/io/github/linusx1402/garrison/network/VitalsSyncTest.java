package io.github.linusx1402.garrison.network;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.network.GuardVitalsPayload.EffectView;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class VitalsSyncTest {
    private static final Identifier STRENGTH = Identifier.withDefaultNamespace("strength");
    private static final Identifier SPEED = Identifier.withDefaultNamespace("speed");

    private static GuardVitalsPayload of(float absorption, int style, EffectView... effects) {
        return new GuardVitalsPayload(1, absorption, style, List.of(effects));
    }

    @Test
    void timeCountingDownIsNoChange() {
        GuardVitalsPayload last = of(0, 0, new EffectView(STRENGTH, 0, 600));
        assertFalse(VitalsSync.differs(last, of(0, 0, new EffectView(STRENGTH, 0, 500)), 100));
        assertFalse(VitalsSync.differs(last, of(0, 0, new EffectView(STRENGTH, 0, 490)), 100), "within the tolerance");
        assertFalse(VitalsSync.differs(last, of(0, 0, new EffectView(STRENGTH, 0, 590)), 10));
    }

    @Test
    void refreshedEffectIsAChange() {
        GuardVitalsPayload last = of(0, 0, new EffectView(STRENGTH, 0, 600));
        assertTrue(VitalsSync.differs(last, of(0, 0, new EffectView(STRENGTH, 0, 600)), 100));
        assertTrue(VitalsSync.differs(last, of(0, 0, new EffectView(STRENGTH, 0, 400)), 100), "time ran slower than expected");
    }

    @Test
    void addedRemovedOrStrongerEffectIsAChange() {
        GuardVitalsPayload last = of(0, 0, new EffectView(STRENGTH, 0, 600));
        assertTrue(VitalsSync.differs(last, of(0, 0), 0));
        assertTrue(VitalsSync.differs(last, of(0, 0, new EffectView(STRENGTH, 0, 600), new EffectView(SPEED, 0, 600)), 0));
        assertTrue(VitalsSync.differs(last, of(0, 0, new EffectView(STRENGTH, 1, 600)), 0));
        assertTrue(VitalsSync.differs(last, of(0, 0, new EffectView(SPEED, 0, 600)), 0));
    }

    @Test
    void absorptionAndStyleAreChanges() {
        GuardVitalsPayload last = of(2, 0);
        assertFalse(VitalsSync.differs(last, of(2, 0), 5));
        assertTrue(VitalsSync.differs(last, of(4, 0), 5));
        assertTrue(VitalsSync.differs(last, of(2, 1), 5));
    }

    @Test
    void anotherMenuIsAlwaysSent() {
        GuardVitalsPayload same = of(0, 0);
        assertTrue(VitalsSync.due(null, new VitalsSync.Sent("menu", same, 100, 10)));
        assertTrue(VitalsSync.due(new VitalsSync.Sent("menu", same, 100, 10), new VitalsSync.Sent("another menu", same, 100, 10)), "closed and reopened");
        assertFalse(VitalsSync.due(new VitalsSync.Sent("menu", same, 100, 10), new VitalsSync.Sent("menu", same, 5000, 4910)), "nothing to show");
    }

    @Test
    void runningEffectIsSentAgainAfterAWhile() {
        VitalsSync.Sent last = new VitalsSync.Sent("menu", of(0, 0, new EffectView(STRENGTH, 0, 600)), 1000, 10);
        assertFalse(VitalsSync.due(last, new VitalsSync.Sent("menu", of(0, 0, new EffectView(STRENGTH, 0, 510)), 1090, 100)));
        assertTrue(VitalsSync.due(last, new VitalsSync.Sent("menu", of(0, 0, new EffectView(STRENGTH, 0, 500)), 1100, 110)));
        assertTrue(VitalsSync.due(last, new VitalsSync.Sent("menu", of(0, 0, new EffectView(STRENGTH, 0, 600)), 1000, 110)), "frozen game");
        VitalsSync.Sent infinite = new VitalsSync.Sent("menu", of(0, 0, new EffectView(STRENGTH, 0, -1)), 1000, 10);
        assertFalse(VitalsSync.due(infinite, new VitalsSync.Sent("menu", infinite.payload(), 9000, 8010)));
    }

    @Test
    void infiniteEffectsStayQuiet() {
        GuardVitalsPayload last = of(0, 0, new EffectView(STRENGTH, 0, -1));
        assertFalse(VitalsSync.differs(last, of(0, 0, new EffectView(STRENGTH, 0, -1)), 5000));
        assertTrue(VitalsSync.differs(last, of(0, 0, new EffectView(STRENGTH, 0, 300)), 5));
    }
}
