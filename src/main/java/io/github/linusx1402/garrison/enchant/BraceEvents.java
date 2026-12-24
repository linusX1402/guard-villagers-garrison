package io.github.linusx1402.garrison.enchant;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.registry.ModEnchantments;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Brace and Impaling Charge: bonus spear damage against targets closing in on the wielder. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class BraceEvents {
    private BraceEvents() {}

    /** Bonus damage for the given levels and closing speed (blocks per tick); 0 unless Brace is present and the target closes in. */
    public static float bonus(int brace, int impalingCharge, double closingPerTick) {
        if (brace <= 0 || closingPerTick <= 0) return 0f;
        double raw = EnchantConfig.BRACE_DAMAGE_PER_LEVEL.get() * brace * (closingPerTick / EnchantConfig.BRACE_SPEED_STEP.get());
        double capped = Math.min(EnchantConfig.BRACE_CAP_PER_LEVEL.get() * brace, raw);
        double scaled = capped * (1.0 + EnchantConfig.IMPALING_CHARGE_BONUS_PER_LEVEL.get() * Math.max(0, impalingCharge));
        return (float) scaled;
    }

    /** Horizontal speed (blocks per tick) of the target toward the wielder; negative when moving away. */
    public static double closingSpeed(LivingEntity wielder, Entity target) {
        Vec3 v = KineticWeapon.getMotion(target).scale(1.0 / 20.0);
        Vec3 d = wielder.position().subtract(target.position());
        d = new Vec3(d.x, 0, d.z);
        if (d.lengthSqr() < 1.0E-7) return 0;
        d = d.normalize();
        return v.x * d.x + v.z * d.z;
    }

    @SubscribeEvent
    static void onIncomingDamage(LivingIncomingDamageEvent e) {
        LivingEntity target = e.getEntity();
        if (target.level().isClientSide()) return;
        DamageSource src = e.getSource();
        if (!(src.getEntity() instanceof LivingEntity wielder) || src.getDirectEntity() != wielder) return;
        // The damage source reports the main hand item; a charging spear is the item in use, which may be in the off hand.
        ItemStack weapon = wielder.isUsingItem() && wielder.getUseItem().is(ItemTags.SPEARS) ? wielder.getUseItem() : src.getWeaponItem();
        if (weapon == null || !weapon.is(ItemTags.SPEARS)) return;
        int brace = ModEnchantments.level(target.level(), ModEnchantments.BRACE, weapon);
        if (brace <= 0) return;
        int impaling = ModEnchantments.level(target.level(), ModEnchantments.IMPALING_CHARGE, weapon);
        float bonus = bonus(brace, impaling, closingSpeed(wielder, target));
        if (bonus > 0) e.setAmount(e.getAmount() + bonus);
    }
}
