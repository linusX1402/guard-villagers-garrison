package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import tallestegg.guardvillagers.common.entities.Guard;

@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class DutyEvents {
    private DutyEvents() {}

    /** The chunk may still be loading here, so everything that reads the world waits for the first tick. */
    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Guard guard)) return;
        if (guard.goalSelector.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof DutyGoal)) return;
        guard.goalSelector.addGoal(0, new LeashGoal(guard));
        guard.goalSelector.addGoal(3, new DutyGoal(guard));
    }

    @SubscribeEvent
    static void onTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof Guard guard && guard.level() instanceof ServerLevel level) {
            DutyState.of(guard).tick(guard, level);
        }
    }

    @SubscribeEvent
    static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewAboutToBeSetTarget();
        if (target == null || !(event.getEntity() instanceof Guard guard)) return;
        DutyState state = DutyState.of(guard);
        DutyZone zone = state.activeZone(guard);
        if (zone != null && !state.mayTarget(guard, zone, target)) event.setCanceled(true);
    }
}
