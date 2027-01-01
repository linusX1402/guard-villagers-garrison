package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.ai.HornEffects.Buff;
import java.util.List;
import net.minecraft.world.item.Instruments;
import org.junit.jupiter.api.Test;

class HornEffectsTest {
    @Test
    void everyHornHasItsOwnEffects() {
        assertEquals(List.of(new Buff("resistance", 0)), HornEffects.of(Instruments.PONDER_GOAT_HORN));
        assertEquals(List.of(new Buff("regeneration", 0)), HornEffects.of(Instruments.SING_GOAT_HORN));
        assertEquals(List.of(new Buff("speed", 0)), HornEffects.of(Instruments.SEEK_GOAT_HORN));
        assertEquals(List.of(new Buff("absorption", 1)), HornEffects.of(Instruments.FEEL_GOAT_HORN));
        assertEquals(List.of(new Buff("resistance", 0), new Buff("regeneration", 0)), HornEffects.of(Instruments.ADMIRE_GOAT_HORN));
        assertEquals(List.of(new Buff("speed", 0), new Buff("resistance", 0)), HornEffects.of(Instruments.YEARN_GOAT_HORN));
        assertEquals(List.of(new Buff("strength", 0), new Buff("speed", 0)), HornEffects.of(Instruments.CALL_GOAT_HORN));
        assertEquals(List.of(new Buff("strength", 0), new Buff("regeneration", 0)), HornEffects.of(Instruments.DREAM_GOAT_HORN));
    }

    @Test
    void unknownHornsGiveSpeed() {
        assertEquals(List.of(new Buff("speed", 0)), HornEffects.of(null));
        assertEquals(List.of(new Buff("speed", 0)), HornEffects.of(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.INSTRUMENT, net.minecraft.resources.Identifier.fromNamespaceAndPath("other", "horn"))));
    }

    @Test
    void anEffectIsNeverWeakenedOrShortened() {
        assertTrue(HornEffects.covered(1, 10, 0, 600));
        assertTrue(HornEffects.covered(0, 600, 0, 600));
        assertFalse(HornEffects.covered(0, 100, 0, 600));
        assertFalse(HornEffects.covered(0, 900, 1, 600));
    }
}
