package io.github.linusx1402.garrison.enchant;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.registry.ModEnchantments;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Concussive Guard: a blocked melee hit may stun the attacker and knock them back. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class ConcussiveGuardEvents {
    private ConcussiveGuardEvents() {
    }

    @SubscribeEvent
    static void onBlock(LivingShieldBlockEvent e) {
        if (!e.getBlocked()) return;
        LivingEntity blocker = e.getEntity();
        if (!(blocker.level() instanceof ServerLevel level)) return;
        DamageSource source = e.getDamageSource();
        if (source.is(DamageTypeTags.IS_PROJECTILE)) return;
        if (!(source.getDirectEntity() instanceof LivingEntity attacker) || source.getEntity() != attacker) return;
        ItemStack shield = blocker.getItemBlockingWith();
        if (shield == null || shield.isEmpty()) return;
        trigger(level, blocker, attacker, shield, blocker.getRandom().nextFloat());
    }

    /** Applies Concussive Guard if the shield has it and the roll passes. Returns true when it fired. */
    public static boolean trigger(ServerLevel level, LivingEntity blocker, LivingEntity attacker, ItemStack shield,
            float roll) {
        int lvl = ModEnchantments.level(level, ModEnchantments.CONCUSSIVE_GUARD, shield);
        if (lvl <= 0 || blocker == attacker) return false;
        double chance = EnchantConfig.CONCUSSIVE_CHANCE_BASE.get()
                + EnchantConfig.CONCUSSIVE_CHANCE_PER_LEVEL.get() * (lvl - 1);
        if (roll >= chance) return false;
        long now = level.getGameTime();
        if (now < blocker.getData(ModEnchantments.CONCUSSIVE_COOLDOWN_UNTIL.get())) return false;
        if (now < attacker.getData(ModEnchantments.STUN_IMMUNE_UNTIL.get())) return false;

        int stunTicks = EnchantConfig.CONCUSSIVE_STUN_TICKS_BASE.get()
                + EnchantConfig.CONCUSSIVE_STUN_TICKS_PER_LEVEL.get() * (lvl - 1);
        double kb = EnchantConfig.CONCUSSIVE_KNOCKBACK.get();
        if (kb > 0) {
            attacker.knockback(kb, blocker.getX() - attacker.getX(), blocker.getZ() - attacker.getZ(),
                    blocker.damageSources().generic(), 0.0F, true);
        }
        attacker.addEffect(new MobEffectInstance(ModEnchantments.STUNNED, stunTicks, 0, false, true, true));
        attacker.setData(ModEnchantments.STUN_IMMUNE_UNTIL.get(),
                now + stunTicks + (long) (EnchantConfig.STUN_IMMUNITY_SECONDS.get() * 20));

        double disableSeconds = EnchantConfig.CONCUSSIVE_SHIELD_DISABLE_SECONDS.get();
        BlocksAttacks ba = shield.get(DataComponents.BLOCKS_ATTACKS);
        if (ba != null) {
            ba.disable(level, blocker, (float) disableSeconds, shield);
        } else {
            blocker.stopUsingItem();
        }
        if (blocker instanceof Guard g) g.disableShieldFor((int) (disableSeconds * 20));
        blocker.setData(ModEnchantments.CONCUSSIVE_COOLDOWN_UNTIL.get(), now + (long) (disableSeconds * 20));
        return true;
    }
}
