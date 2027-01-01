package io.github.linusx1402.garrison.enchant;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.registry.ModEnchantments;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Forceful (faster bolts), Heavy Draw (no critical hits, so its damage is steady) and Armour Piercing (flat armour ignore)
 * for crossbow-fired projectiles, for every shooter. Heavy Draw's damage and reload time are in its enchantment JSON.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class CrossbowEnchantEvents {
    private static final String FORCEFUL_APPLIED = GarrisonMod.MOD_ID + ".forceful_applied";

    private CrossbowEnchantEvents() {}

    /** Velocity multiplier of Forceful at the given level. */
    public static double forcefulFactor(int level) {
        return 1.0 + level * EnchantConfig.FORCEFUL_VELOCITY_PER_LEVEL.get();
    }

    /** Armour value left after Armour Piercing at the given level, never below 0. */
    public static float armourAfterPiercing(float armour, int level) {
        return (float) Math.max(0.0, armour - level * EnchantConfig.ARMOUR_PIERCING_PER_LEVEL.get());
    }

    private static boolean isCrossbow(ItemStack stack) {
        return stack != null && stack.getItem() instanceof CrossbowItem;
    }

    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide() || e.loadedFromDisk()) return;
        if (!(e.getEntity() instanceof AbstractArrow arrow)) return;
        ItemStack weapon = arrow.getWeaponItem();
        if (!isCrossbow(weapon)) return;
        if (ModEnchantments.level(e.getLevel(), ModEnchantments.HEAVY_DRAW, weapon) > 0) arrow.setCritArrow(false);
        int level = ModEnchantments.level(e.getLevel(), ModEnchantments.FORCEFUL, weapon);
        if (level <= 0) return;
        // The tag is saved with the arrow, so changing dimension (which joins again) does not speed it up twice.
        if (!arrow.addTag(FORCEFUL_APPLIED)) return;
        arrow.setDeltaMovement(arrow.getDeltaMovement().scale(forcefulFactor(level)));
    }

    @SubscribeEvent
    static void onIncomingDamage(LivingIncomingDamageEvent e) {
        DamageSource source = e.getSource();
        if (!(source.getDirectEntity() instanceof AbstractArrow)) return;
        if (source.is(DamageTypeTags.BYPASSES_ARMOR)) return;
        ItemStack weapon = source.getWeaponItem();
        if (!isCrossbow(weapon)) return;
        LivingEntity victim = e.getEntity();
        int level = ModEnchantments.level(victim.level(), ModEnchantments.ARMOUR_PIERCING, weapon);
        if (level <= 0) return;
        e.addReductionModifier(DamageContainer.Reduction.ARMOR, (container, reductionIn) -> {
            float dmg = container.getNewDamage(); // damage before the armour reduction is applied
            float armour = victim.getArmorValue();
            float toughness = (float) victim.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            float after = CombatRules.getDamageAfterAbsorb(
                    victim, dmg, container.getSource(), armourAfterPiercing(armour, level), toughness);
            return Math.min(reductionIn, Math.max(0f, dmg - after));
        });
    }
}
