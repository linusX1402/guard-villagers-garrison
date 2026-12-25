package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.rules.GearPickupRules.Slot;
import java.util.EnumSet;
import java.util.List;
import org.junit.jupiter.api.Test;

class GearPickupRulesTest {
    @Test
    void wantsOnlyForAnEmptyMatchingSlot() {
        assertTrue(GearPickupRules.wants(Slot.HEAD, EnumSet.of(Slot.HEAD, Slot.FEET)));
        assertFalse(GearPickupRules.wants(Slot.CHEST, EnumSet.of(Slot.HEAD, Slot.FEET)), "chest is filled");
        assertFalse(GearPickupRules.wants(Slot.HEAD, EnumSet.noneOf(Slot.class)), "no swapping for better gear");
        assertTrue(GearPickupRules.wants(Slot.OFFHAND, EnumSet.of(Slot.OFFHAND)), "shield for an empty off hand");
    }

    @Test
    void onlyArmourWithAnArmourValueCounts() {
        assertEquals(Slot.NONE, GearPickupRules.armourSlot(Slot.CHEST, 0.0), "elytra");
        assertEquals(Slot.NONE, GearPickupRules.armourSlot(Slot.HEAD, 0.0), "carved pumpkin, mob head");
        assertEquals(Slot.HEAD, GearPickupRules.armourSlot(Slot.HEAD, 2.0));
        assertEquals(Slot.OFFHAND, GearPickupRules.armourSlot(Slot.OFFHAND, 0.0), "a shield stays allowed");
    }

    @Test
    void nonGearIsNeverWanted() {
        assertFalse(GearPickupRules.wants(Slot.NONE, EnumSet.allOf(Slot.class)));
    }

    @Test
    void rangeAndTakeDistance() {
        assertTrue(GearPickupRules.inRange(64.0));
        assertFalse(GearPickupRules.inRange(64.1));
        assertTrue(GearPickupRules.closeEnough(2.25));
        assertFalse(GearPickupRules.closeEnough(2.26));
    }

    @Test
    void nearestPicksTheClosestEligible() {
        assertEquals(2, GearPickupRules.nearest(List.of(false, true, true), List.of(1.0, 9.0, 4.0)));
        assertEquals(-1, GearPickupRules.nearest(List.of(false), List.of(1.0)));
        assertEquals(-1, GearPickupRules.nearest(List.of(), List.of()));
    }
}
