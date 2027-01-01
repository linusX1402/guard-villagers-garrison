package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.world.entity.EntitySpawnReason;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** The horn of a guard that spawns by itself. Worldgen guards get theirs in {@code GuardSpawns}; loaded guards never. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class HornSpawnEvents {
    private HornSpawnEvents() {}

    @SubscribeEvent
    static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof Guard guard)) return;
        EntitySpawnReason reason = event.getSpawnType();
        if (reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION && reason != EntitySpawnReason.STRUCTURE
                && reason != EntitySpawnReason.REINFORCEMENT) return;
        GuardHorns.rollSpawn(guard, event.getLevel().registryAccess(), guard.getRandom(), event.getLevel().getBiome(guard.blockPosition()));
    }
}
