package io.github.linusx1402.garrison.worldgen;

import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Gear rule for guards that shoot: a bow or crossbow needs both hands, so they never carry a shield. Their offhand
 * holds simple food about half of the time and stays empty otherwise. Melee guards are not touched.
 *
 * <p>Applied after the equipment roll, for guards of garrison buildings and for village guards the base mod rolls.
 */
public final class RangedOffhand {
    /** Plain food a guard could carry along. */
    private static final Item[] FOODS = {Items.BREAD, Items.BAKED_POTATO, Items.APPLE, Items.COOKED_COD, Items.COOKED_MUTTON, Items.CARROT};

    private RangedOffhand() {}

    /** Whether the stack is a bow, a crossbow or another projectile weapon (modded ones included). */
    public static boolean isRanged(ItemStack stack) {
        return stack.getItem() instanceof ProjectileWeaponItem;
    }

    /** The offhand a ranged guard gets: about half of the time one of a few plain foods, otherwise nothing. */
    public static ItemStack pickOffhand(RandomSource random) {
        if (random.nextBoolean()) return ItemStack.EMPTY;
        return new ItemStack(FOODS[random.nextInt(FOODS.length)], 1 + random.nextInt(4));
    }

    /**
     * Replaces a shield (or an empty offhand) of a guard holding a ranged weapon by {@link #pickOffhand}. Goes through
     * {@code setItemSlot}, which the base mod mirrors into the guard's inventory, so no shield stays behind there.
     */
    public static void apply(Guard guard, RandomSource random) {
        if (!isRanged(guard.getMainHandItem())) return;
        ItemStack offhand = guard.getOffhandItem();
        if (!offhand.isEmpty() && !offhand.is(Items.SHIELD)) return;
        guard.setItemSlot(EquipmentSlot.OFFHAND, pickOffhand(random));
    }
}
