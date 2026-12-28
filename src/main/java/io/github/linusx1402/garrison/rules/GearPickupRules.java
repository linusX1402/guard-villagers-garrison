package io.github.linusx1402.garrison.rules;

import java.util.List;
import java.util.Set;

/** Which loose items a guard picks up from the ground, free of Minecraft types. Only gear for an empty slot, never a swap. */
public final class GearPickupRules {
    /** Slots a ground item can fill. {@code NONE} marks an item that is no wearable gear (weapons, food, ...). */
    public enum Slot { HEAD, CHEST, LEGS, FEET, OFFHAND, NONE }

    /** How far from itself a guard looks for gear, in blocks. */
    public static final double RANGE = 8.0;
    /** Distance at which the guard takes the item, in blocks. */
    public static final double TAKE_DISTANCE = 1.5;

    private GearPickupRules() {}

    /** An armour piece counts only with an armour value above 0 (elytra, carved pumpkins and mob heads have none); a shield (off hand) stays. */
    public static Slot armourSlot(Slot slot, double armourValue) {
        return slot == Slot.OFFHAND || armourValue > 0 ? slot : Slot.NONE;
    }

    /** True when an item for {@code itemSlot} fills one of the guard's empty slots. */
    public static boolean wants(Slot itemSlot, Set<Slot> emptySlots) {
        return itemSlot != Slot.NONE && emptySlots.contains(itemSlot);
    }

    /** True when a ground item goes into the store: the option is on, the item has a use, and the store has room for it. */
    public static boolean wantsForStore(boolean enabled, boolean useful, boolean hasRoom) {
        return enabled && useful && hasRoom;
    }

    /** True when the item lies within {@link #RANGE} blocks. */
    public static boolean inRange(double distanceSqr) {
        return distanceSqr <= RANGE * RANGE;
    }

    /** True when the guard stands close enough to take the item. */
    public static boolean closeEnough(double distanceSqr) {
        return distanceSqr <= TAKE_DISTANCE * TAKE_DISTANCE;
    }

    /** Index of the nearest eligible candidate, or -1. {@code eligible} and {@code distanceSqr} are parallel lists. */
    public static int nearest(List<Boolean> eligible, List<Double> distanceSqr) {
        int best = -1;
        for (int i = 0; i < eligible.size(); i++) {
            if (!eligible.get(i)) continue;
            if (best < 0 || distanceSqr.get(i) < distanceSqr.get(best)) best = i;
        }
        return best;
    }
}
