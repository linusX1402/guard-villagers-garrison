package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Who hurt a guard lately: entity id to the game time of its last hit, kept about 5 s. Vanilla only remembers the last
 * attacker. Transient; the arrow's owner counts as the attacker.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class AttackerLog {
    /** How long a hit is remembered, in ticks. */
    public static final int MEMORY = 100;
    /** Returned by {@link #sinceHit} when there was no recent hit. */
    public static final int NEVER = Integer.MAX_VALUE;

    private static final Map<Guard, Map<Integer, Long>> HITS = new WeakHashMap<>();

    private AttackerLog() {}

    /** Ticks since {@code enemy} last hurt the guard, or {@link #NEVER}. */
    public static int sinceHit(Guard guard, LivingEntity enemy) {
        Map<Integer, Long> m = HITS.get(guard);
        if (m == null) return NEVER;
        Long t = m.get(enemy.getId());
        if (t == null) return NEVER;
        long d = guard.level().getGameTime() - t;
        return d > MEMORY ? NEVER : (int) Math.max(0, d);
    }

    public static void record(Guard guard, LivingEntity enemy) {
        long now = guard.level().getGameTime();
        Map<Integer, Long> m = HITS.computeIfAbsent(guard, g -> new HashMap<>());
        m.values().removeIf(t -> now - t > MEMORY);
        m.put(enemy.getId(), now);
    }

    @SubscribeEvent
    static void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Guard guard) || guard.level().isClientSide()) return;
        Entity source = event.getSource().getEntity();
        if (source instanceof LivingEntity attacker && attacker != guard) record(guard, attacker);
    }

    @SubscribeEvent
    static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof Guard guard) HITS.remove(guard);
    }
}
