package io.github.linusx1402.garrison.rules;

/** Decisions for moving an item from a guard's store into its off hand. Pure, so it is unit-tested. */
public final class StoreHandRules {
    private StoreHandRules() {}

    /**
     * Eat from the store: hurt, empty off hand, food in the store, out of combat. When the guard would rather put on
     * a spare shield (a melee guard with one in the store), the shield wins and food stays in the store.
     *
     * @param meleeShieldCarrier true for a guard that takes a spare shield (not a ranged guard)
     */
    public static boolean shouldEat(boolean hurt, boolean offhandEmpty, boolean hasFood, boolean inCombat,
                                    boolean hasSpareShield, boolean meleeShieldCarrier) {
        if (!hurt || !offhandEmpty || !hasFood || inCombat) return false;
        return !(hasSpareShield && meleeShieldCarrier);
    }

    /** Equip a spare shield: empty off hand, a shield in the store, and no ranged weapon in the main hand. */
    public static boolean shouldEquipShield(boolean offhandEmpty, boolean hasSpareShield, boolean ranged) {
        return offhandEmpty && hasSpareShield && !ranged;
    }
}
