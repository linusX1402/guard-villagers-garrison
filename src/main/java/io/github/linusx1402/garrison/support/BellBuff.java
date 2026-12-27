package io.github.linusx1402.garrison.support;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** A rung bell gives nearby guards a short Resistance, but only in a raid or with hostile mobs near. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class BellBuff {
    private record BellKey(ResourceKey<Level> dimension, long pos) {}

    /** Game time of each bell's last effect. Cleared when the server stops; stale entries are pruned when it grows. */
    private static final Map<BellKey, Long> LAST_BUFF = new HashMap<>();
    private static final int PRUNE_ABOVE = 256;

    private BellBuff() {}

    /** Called on the server for every ring of a bell block entity ({@code BellBlockEntity.onHit}). */
    public static void onRing(ServerLevel level, BlockPos pos) {
        int seconds = GarrisonConfig.BELL_BUFF_SECONDS.get();
        if (seconds <= 0) return;
        long now = level.getGameTime();
        BellKey key = new BellKey(level.dimension(), pos.asLong());
        long cooldown = GarrisonConfig.BELL_BUFF_COOLDOWN_SECONDS.get() * 20L;
        long last = LAST_BUFF.getOrDefault(key, BellBuffRules.NEVER);
        // Cheapest test first: a bell still on cooldown skips the entity scans.
        if (!BellBuffRules.shouldBuff(true, true, now, last, cooldown)) return;
        boolean raid = ClericRaid.ongoing(level, pos);
        if (!BellBuffRules.shouldBuff(raid, raid || hostileNear(level, pos), now, last, cooldown)) return;

        int radius = GarrisonConfig.BELL_BUFF_RADIUS.get();
        AABB box = new AABB(pos).inflate(radius);
        for (Guard guard : level.getEntitiesOfClass(Guard.class, box)) {
            if (!guard.isAlive() || !pos.closerToCenterThan(guard.position(), radius)) continue;
            guard.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, seconds * 20,
                    GarrisonConfig.BELL_BUFF_LEVEL.get() - 1, false, true));
        }
        LAST_BUFF.put(key, now);
        if (LAST_BUFF.size() > PRUNE_ABOVE) LAST_BUFF.values().removeIf(t -> now < t || now - t >= cooldown);
    }

    private static boolean hostileNear(ServerLevel level, BlockPos pos) {
        int radius = GarrisonConfig.BELL_BUFF_HOSTILE_RADIUS.get();
        List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(radius),
                e -> e instanceof Enemy && e.isAlive());
        for (LivingEntity e : near) if (pos.closerToCenterThan(e.position(), radius)) return true;
        return false;
    }

    /** Forgets all cooldowns (server stop, tests). */
    public static void clear() {
        LAST_BUFF.clear();
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        clear();
    }
}
