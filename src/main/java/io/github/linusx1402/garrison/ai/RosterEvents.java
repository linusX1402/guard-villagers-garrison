package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Keeps the saved roster in step with guards entering and leaving the world. Periodic updates while loaded run in
 * {@link DutyState}; order changes go through {@link GuardDuties#set}. Server only.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class RosterEvents {
    private RosterEvents() {}

    /** Chunk load, spawn and dimension change. Lowest priority, so a join another mod cancels is not listed. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof Guard guard) Rosters.update(guard);
    }

    /**
     * Killed or discarded: off the roster. Unloaded: the last position and time are kept. On a normal chunk
     * unload the event comes before the removal, so there is no removal reason yet. A dimension change does nothing here;
     * the join in the new level updates the entry.
     */
    @SubscribeEvent
    static void onLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel) || !(event.getEntity() instanceof Guard guard)) return;
        if (guard.getRemovalReason() == Entity.RemovalReason.CHANGED_DIMENSION) return;
        Rosters.update(guard);
    }

    /** Dead guards leave the roster at once, before the death animation ends and the entity is removed. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof Guard guard && guard.level() instanceof ServerLevel level) {
            GarrisonData.get(level.getServer()).removeRoster(guard.getUUID());
        }
    }
}
