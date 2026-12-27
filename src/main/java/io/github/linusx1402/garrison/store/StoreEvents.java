package io.github.linusx1402.garrison.store;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** A dying guard drops everything in its store, once. Items with the vanishing curse are lost. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class StoreEvents {
    private StoreEvents() {}

    @SubscribeEvent
    static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof Guard guard) || guard.level().isClientSide()) return;
        for (ItemStack stack : GuardStore.of(guard).drainAll()) {
            if (EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) continue;
            ItemEntity drop = new ItemEntity(guard.level(), guard.getX(), guard.getY(), guard.getZ(), stack);
            drop.setDefaultPickUpDelay();
            event.getDrops().add(drop);
        }
    }
}
