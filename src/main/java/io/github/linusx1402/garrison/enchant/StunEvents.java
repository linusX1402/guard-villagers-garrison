package io.github.linusx1402.garrison.enchant;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.registry.ModEnchantments;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

/** A stunned entity cannot attack in melee or fire new projectiles. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class StunEvents {
    private StunEvents() {
    }

    @SubscribeEvent
    static void onIncomingDamage(LivingIncomingDamageEvent e) {
        if (e.getSource().getEntity() instanceof LivingEntity a && a == e.getSource().getDirectEntity()
                && a.hasEffect(ModEnchantments.STUNNED)) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    static void onPlayerAttack(AttackEntityEvent e) {
        if (e.getEntity().hasEffect(ModEnchantments.STUNNED)) e.setCanceled(true);
    }

    @SubscribeEvent
    static void onProjectileJoin(EntityJoinLevelEvent e) {
        if (e.getLevel().isClientSide()) return;
        if (e.getEntity() instanceof Projectile p && p.tickCount == 0 && p.getOwner() instanceof LivingEntity o
                && o.hasEffect(ModEnchantments.STUNNED)) {
            e.setCanceled(true);
        }
    }
}
