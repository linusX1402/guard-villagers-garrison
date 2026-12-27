package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.store.GuardStore;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import tallestegg.guardvillagers.common.entities.Guard;

/** The one place that moves a stack from a guard's store into its off hand. */
public final class StoreHand {
    private StoreHand() {}

    /**
     * Moves the whole stack in {@code storeSlot} to the empty off hand. The off hand is set first (through
     * {@code setItemSlot}, which keeps the base mod's inventory in step) and the store slot cleared after, so a failure
     * before the clear changes nothing. Returns false when nothing was moved.
     */
    public static boolean moveToOffhand(Guard guard, int storeSlot) {
        GuardStore store = GuardStore.of(guard);
        if (storeSlot < 0 || storeSlot >= GuardStore.SIZE) return false;
        if (!guard.getOffhandItem().isEmpty()) return false;
        ItemStack stack = store.getItem(storeSlot);
        if (stack.isEmpty()) return false;
        guard.setItemSlot(EquipmentSlot.OFFHAND, stack.copy());
        if (guard.getOffhandItem().isEmpty()) return false;
        store.setItem(storeSlot, ItemStack.EMPTY);
        return true;
    }

    /**
     * Moves one item from {@code storeSlot} to the empty off hand (off hand set first, then the slot shrunk by one).
     * Used for eating, so a stack never ends up in the off hand. Returns false when nothing was moved.
     */
    public static boolean moveOneToOffhand(Guard guard, int storeSlot) {
        GuardStore store = GuardStore.of(guard);
        if (storeSlot < 0 || storeSlot >= GuardStore.SIZE) return false;
        if (!guard.getOffhandItem().isEmpty()) return false;
        ItemStack stack = store.getItem(storeSlot);
        if (stack.isEmpty()) return false;
        guard.setItemSlot(EquipmentSlot.OFFHAND, stack.copyWithCount(1));
        if (guard.getOffhandItem().isEmpty()) return false;
        store.takeOne(storeSlot);
        return true;
    }
}
