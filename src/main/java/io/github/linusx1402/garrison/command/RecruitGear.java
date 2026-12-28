package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.ai.MainHandMeal;
import io.github.linusx1402.garrison.rules.RecruitRules;
import io.github.linusx1402.garrison.rules.RecruitRules.GearSlot;
import io.github.linusx1402.garrison.rules.RecruitRules.Piece;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Reads a guard's gear for the recruit price: which worn armour, main-hand weapon and off-hand shield count and of what
 * material. The price itself is {@link RecruitRules#gearSurcharge}.
 */
public final class RecruitGear {
    private RecruitGear() {}

    private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** Empty slots count nothing; armour only in a slot it fits; main hand only a weapon; off hand only a shield. */
    public static List<Piece> pieces(LivingEntity guard) {
        List<Piece> pieces = new ArrayList<>();
        for (EquipmentSlot slot : ARMOUR) {
            ItemStack stack = guard.getItemBySlot(slot);
            Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
            if (!stack.isEmpty() && equippable != null && equippable.slot() == slot) {
                pieces.add(new Piece(GearSlot.ARMOUR, tier(stack)));
            }
        }
        // A guard caught mid-meal holds food in the main hand; its stowed weapon is what counts.
        ItemStack main = guard instanceof Guard g ? MainHandMeal.effectiveMainHand(g) : guard.getMainHandItem();
        if (isWeapon(main)) pieces.add(new Piece(GearSlot.WEAPON, weaponTier(main)));
        ItemStack off = guard.getOffhandItem();
        if (isShield(off)) pieces.add(new Piece(GearSlot.OFFHAND, RecruitRules.TIER_IRON));
        return pieces;
    }

    private static String path(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }

    private static boolean isShield(ItemStack stack) {
        return !stack.isEmpty() && path(stack).endsWith("shield");
    }

    private static boolean isWeapon(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SPEARS)) return true;
        String path = path(stack);
        return path.equals("bow") || path.equals("crossbow") || path.equals("trident");
    }

    private static double weaponTier(ItemStack stack) {
        String path = path(stack);
        if (path.equals("trident")) return RecruitRules.TIER_DIAMOND;
        if (path.equals("bow") || path.equals("crossbow")) return RecruitRules.TIER_IRON;
        return tier(stack);
    }

    /** The material tier from the registry path prefix; iron (1.0) for anything else, e.g. a modded item. */
    static double tier(ItemStack stack) {
        String path = path(stack);
        if (path.startsWith("netherite_")) return RecruitRules.TIER_NETHERITE;
        if (path.startsWith("diamond_")) return RecruitRules.TIER_DIAMOND;
        if (path.startsWith("leather_")) return RecruitRules.TIER_LEATHER;
        if (path.startsWith("golden_") || path.startsWith("chainmail_") || path.startsWith("copper_")) return RecruitRules.TIER_LIGHT;
        return RecruitRules.TIER_IRON;
    }
}
