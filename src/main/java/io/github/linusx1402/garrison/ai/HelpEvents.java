package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Triggers for {@link Helping}: a guard takes a target, or a villager is hurt by an attacker. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class HelpEvents {
    private HelpEvents() {}

    /** Low priority and not for cancelled events: only targets the guard really takes call for help. */
    @SubscribeEvent(priority = EventPriority.LOW, receiveCanceled = false)
    static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || !(event.getEntity() instanceof Guard guard) || !(guard.level() instanceof ServerLevel level)) return;
        Helping.onThreat(level, guard, target);
    }

    @SubscribeEvent
    static void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Villager villager) || !(villager.level() instanceof ServerLevel level)) return;
        if (event.getSource().getEntity() instanceof LivingEntity attacker) Helping.onThreat(level, villager, attacker);
    }
}
