package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Second line behind the stab mixin: damage from a guard's spear to an ally is cancelled, whatever path it took.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class AllyDamageEvents {
    private AllyDamageEvents() {}

    @SubscribeEvent
    static void onIncomingDamage(LivingIncomingDamageEvent e) {
        LivingEntity target = e.getEntity();
        if (target.level().isClientSide()) return;
        DamageSource src = e.getSource();
        if (!(src.getEntity() instanceof Guard guard) || src.getDirectEntity() != guard) return;
        // The damage source reports the main hand item; a charging spear is the item in use.
        ItemStack weapon = guard.isUsingItem() && guard.getUseItem().is(ItemTags.SPEARS) ? guard.getUseItem() : src.getWeaponItem();
        if (weapon == null || !weapon.is(ItemTags.SPEARS)) return;
        if (Allies.isAlly(guard, target)) e.setCanceled(true);
    }
}
