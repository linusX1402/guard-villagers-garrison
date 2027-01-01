package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Holds a guard's new target while it blows a goat horn first ({@link HornCall#intercept}); runs before the help calls. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class HornEvents {
    private HornEvents() {}

    @SubscribeEvent(priority = EventPriority.HIGH, receiveCanceled = false)
    static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || !(event.getEntity() instanceof Guard guard) || !(guard.level() instanceof ServerLevel level)) return;
        if (HornCall.intercept(level, guard, target)) event.setCanceled(true);
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        HornCall.reset();
    }
}
