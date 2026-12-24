package io.github.linusx1402.garrison.enchant;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.registry.ModEnchantments;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;

/** War Barding: knockback resistance and reduced damage while charging, for any entity wearing the armour in BODY. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class WarBardingEvents {
    private WarBardingEvents() {}

    public static float knockbackFactor(int level) {
        if (level <= 0) return 1.0f;
        double resist = Math.min(1.0, EnchantConfig.WAR_BARDING_KNOCKBACK_RESIST_PER_LEVEL.get() * level);
        return (float) (1.0 - resist);
    }

    public static float chargeDamageFactor(int level) {
        if (level <= 1) return 1.0f;
        double reduction = EnchantConfig.WAR_BARDING_CHARGE_REDUCTION_PER_LEVEL_ABOVE_FIRST.get() * (level - 1);
        return (float) (1.0 - Math.max(0.0, Math.min(1.0, reduction)));
    }

    public static boolean isCharging(LivingEntity entity) {
        if (entity.getControllingPassenger() == null && !entity.isVehicle()) return false;
        Vec3 move = entity.getKnownMovement();
        double min = EnchantConfig.WAR_BARDING_CHARGE_MIN_SPEED.get();
        return move.x * move.x + move.z * move.z >= min * min;
    }

    private static int level(LivingEntity entity) {
        return ModEnchantments.level(entity.level(), ModEnchantments.WAR_BARDING, entity.getItemBySlot(EquipmentSlot.BODY));
    }

    @SubscribeEvent
    public static void onKnockBack(LivingKnockBackEvent e) {
        int level = level(e.getEntity());
        if (level > 0) e.setStrength(e.getStrength() * knockbackFactor(level));
    }

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent e) {
        LivingEntity entity = e.getEntity();
        int level = level(entity);
        if (level >= 2 && isCharging(entity)) e.setAmount(e.getAmount() * chargeDamageFactor(level));
    }
}
