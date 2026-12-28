package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StowedWeapon;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DeathProtection;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Totems of undying (anything with {@code death_protection}) in a guard's pouch. Vanilla only looks at the two hands and
 * does that before the death event, so by the time this runs the hands hold no totem; the weapon stowed during a meal and
 * the pouch are checked here. The death is canceled at the highest priority, so the roster, reputation, mount and
 * pouch-drop code never see it. Server only.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class GuardTotems {
    private GuardTotems() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Guard guard) || !(guard.level() instanceof ServerLevel)) return;
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (tryUse(guard, event)) event.setCanceled(true);
    }

    private static boolean tryUse(Guard guard, LivingDeathEvent event) {
        // A totem put aside as the "weapon" of a meal in progress counts as a hand totem and goes first.
        StowedWeapon stowed = guard.getData(ModAttachments.STOWED_WEAPON.get());
        if (stowed.active() && stowed.weapon().has(DataComponents.DEATH_PROTECTION)) {
            ItemStack used = stowed.weapon().copy();
            if (CommonHooks.onLivingUseTotem(guard, event.getSource(), used, InteractionHand.MAIN_HAND)) {
                ItemStack rest = stowed.weapon().copy();
                rest.shrink(1);
                guard.setData(ModAttachments.STOWED_WEAPON.get(), new StowedWeapon(true, rest));
                revive(guard, used);
                return true;
            }
        }
        GuardStore store = GuardStore.of(guard);
        for (int i = 0; i < GuardStore.SIZE; i++) {
            ItemStack item = store.getItem(i);
            if (item.isEmpty() || !item.has(DataComponents.DEATH_PROTECTION)) continue;
            if (!CommonHooks.onLivingUseTotem(guard, event.getSource(), item, InteractionHand.MAIN_HAND)) continue;
            ItemStack used = item.copyWithCount(1);
            store.takeOne(i);
            revive(guard, used);
            return true;
        }
        return false;
    }

    /** What vanilla does after the totem is used up, plus ending a meal so the weapon and the drink are not lost. */
    private static void revive(Guard guard, ItemStack used) {
        DeathProtection protection = used.get(DataComponents.DEATH_PROTECTION);
        guard.setHealth(1.0F);
        if (protection != null) protection.applyEffects(used, guard);
        guard.level().broadcastEntityEvent(guard, (byte) 35);
        MainHandMeal.end(guard);
    }
}
