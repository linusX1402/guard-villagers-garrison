package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StowedWeapon;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The one place that swaps a guard's main hand for a meal from its pouch. {@link #begin} puts the weapon into the
 * {@code stowed_weapon} attachment (saved, never a pouch slot) and one pouch item into the main hand; {@link #end} gives
 * everything back. {@code end} is safe to call at any time, twice, and when no meal is under way.
 */
public final class MainHandMeal {
    private static final Identifier SLOW_ID = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "eating");

    private MainHandMeal() {}

    /** True from {@link #begin} to {@link #end}. Not inferred from the weapon: an unarmed guard eats too. */
    public static boolean isEating(Guard guard) {
        return guard.getData(ModAttachments.STOWED_WEAPON.get()).active();
    }

    /** The weapon the guard fights with: the stowed one during a meal, otherwise the main hand. */
    public static ItemStack effectiveMainHand(Guard guard) {
        StowedWeapon stowed = guard.getData(ModAttachments.STOWED_WEAPON.get());
        return stowed.active() ? stowed.weapon() : guard.getMainHandItem();
    }

    /** Takes one item from {@code storeSlot} into the main hand and starts eating it. False (nothing changed) if that fails. */
    public static boolean begin(Guard guard, int storeSlot) {
        if (guard.level().isClientSide() || isEating(guard) || storeSlot < 0 || storeSlot >= GuardStore.SIZE) return false;
        GuardStore store = GuardStore.of(guard);
        ItemStack food = store.getItem(storeSlot);
        if (food.isEmpty()) return false;
        // The attachment first: a crash between the steps then loses nothing, end() on the next load repairs it.
        guard.setData(ModAttachments.STOWED_WEAPON.get(), new StowedWeapon(true, guard.getMainHandItem().copy()));
        guard.setItemSlot(EquipmentSlot.MAINHAND, food.copyWithCount(1));
        if (guard.getMainHandItem().isEmpty()) {
            end(guard);
            return false;
        }
        store.takeOne(storeSlot);
        guard.startUsingItem(InteractionHand.MAIN_HAND);
        if (!guard.isUsingItem()) {
            end(guard);
            return false;
        }
        // Transient: never saved, so a meal cut off by a save leaves no slow guard behind.
        AttributeInstance speed = guard.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(SLOW_ID, -0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        return true;
    }

    /**
     * Stops eating. What is left in the main hand (an unfinished item, a bowl or bottle) goes back to the pouch, or drops at
     * the guard's feet if there is no room; then the weapon returns. Does nothing when no meal is under way.
     */
    public static void end(Guard guard) {
        if (guard.level().isClientSide()) return;
        StowedWeapon stowed = guard.getData(ModAttachments.STOWED_WEAPON.get());
        if (!stowed.active()) return;
        guard.setData(ModAttachments.STOWED_WEAPON.get(), StowedWeapon.NONE);
        guard.stopUsingItem();
        AttributeInstance speed = guard.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(SLOW_ID);
        ItemStack leftover = guard.getMainHandItem().copy();
        if (!leftover.isEmpty()) {
            ItemStack rest = GuardStore.of(guard).insert(leftover);
            if (!rest.isEmpty() && guard.level() instanceof ServerLevel level) {
                ItemEntity drop = new ItemEntity(level, guard.getX(), guard.getY(), guard.getZ(), rest);
                drop.setDefaultPickUpDelay();
                level.addFreshEntity(drop);
            }
        }
        guard.setItemSlot(EquipmentSlot.MAINHAND, stowed.weapon().copy());
    }
}
