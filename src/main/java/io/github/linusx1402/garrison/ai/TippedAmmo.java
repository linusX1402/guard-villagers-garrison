package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.store.GuardStore;
import tallestegg.guardvillagers.common.entities.Guard;
import io.github.linusx1402.garrison.store.StoreUses;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Ranged guards shoot a tipped or spectral arrow from their pouch before the endless plain arrow. */
public final class TippedAmmo {
    private TippedAmmo() {}

    /** Only bows and crossbows draw from the pouch; swords, shields and everything else never do. */
    public static boolean usesPouchAmmo(Item weapon) {
        return weapon instanceof BowItem || weapon instanceof CrossbowItem;
    }

    /** Removes one tipped arrow from the store and returns a separate count-1 copy; EMPTY when there is none. */
    public static ItemStack take(GuardStore store) {
        int slot = store.find(StoreUses.TIPPED_ARROW);
        return slot < 0 ? ItemStack.EMPTY : store.takeOne(slot);
    }

    /** Uses up one special arrow held in the off hand (a manual hand-over); the rest is written back, the live stack never leaves. */
    public static ItemStack takeFromOffHand(Guard guard) {
        ItemStack held = guard.getOffhandItem();
        if (!StoreUses.TIPPED_ARROW.matches(held)) return ItemStack.EMPTY;
        ItemStack one = held.copyWithCount(1);
        ItemStack rest = held.copy();
        rest.shrink(1);
        guard.setItemSlot(EquipmentSlot.OFFHAND, rest);
        return one;
    }

    /** The arrow for one shot with {@code weapon}, taken from the store, or EMPTY to keep the base behaviour. */
    public static ItemStack forShot(ItemStack weapon, GuardStore store) {
        return usesPouchAmmo(weapon.getItem()) ? take(store) : ItemStack.EMPTY;
    }
}
