package io.github.linusx1402.garrison.rules;

/** Decisions for eating from a guard's pouch and for taking a spare shield. Pure, so it is unit-tested. */
public final class StoreHandRules {
    private StoreHandRules() {}

    /**
     * Eat from the pouch with the main hand: hurt, food in the pouch, out of combat, not already using an item. The off
     * hand (shield or not) and a spare shield in the pouch do not matter.
     */
    public static boolean shouldEat(boolean hurt, boolean hasFood, boolean inCombat, boolean usingItem) {
        return hurt && hasFood && !inCombat && !usingItem;
    }

    /** Equip a spare shield: empty off hand, a shield in the store, and no ranged weapon in the main hand. */
    public static boolean shouldEquipShield(boolean offhandEmpty, boolean hasSpareShield, boolean ranged) {
        return offhandEmpty && hasSpareShield && !ranged;
    }
}
