package io.github.linusx1402.garrison.store;

import io.github.linusx1402.garrison.GarrisonMod;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.neoforged.bus.api.EventPriority;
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
        event.getDrops().addAll(drain(guard));
    }

    /**
     * Safety net for a drops event cancelled by another mod before our handler ran: whatever is still in the store is
     * spawned directly. A cancel after our handler already moved the items into the list is accepted as lost.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    static void onDropsCancelled(LivingDropsEvent event) {
        if (!event.isCanceled() || !(event.getEntity() instanceof Guard guard) || guard.level().isClientSide()) return;
        dropAll(guard);
    }

    /**
     * Drains the store and spawns the items at the guard. For a guard that is replaced and discarded without a drops
     * event (zombie conversion, lightning). Items with the vanishing curse are lost.
     */
    public static void dropAll(Guard guard) {
        if (guard.level().isClientSide()) return;
        for (ItemEntity drop : drain(guard)) guard.level().addFreshEntity(drop);
    }

    private static List<ItemEntity> drain(Guard guard) {
        List<ItemEntity> out = new ArrayList<>();
        for (ItemStack stack : GuardStore.of(guard).drainAll()) {
            if (EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) continue;
            ItemEntity drop = new ItemEntity(guard.level(), guard.getX(), guard.getY(), guard.getZ(), stack);
            drop.setDefaultPickUpDelay();
            out.add(drop);
        }
        return out;
    }
}
