package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.HealthSync;
import io.github.linusx1402.garrison.rules.RecoveryRule;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Guard max health (base 20 in the base mod, 30 here, plus a Hard bonus) and regeneration out of combat. The base
 * value is set directly, not as a modifier: the saved health is clamped when the entity loads, before any modifier
 * could be applied again.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class GuardHealth {
    @SubscribeEvent
    static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        LAST_COMBAT.clear();
    }

    private static final int SYNC_INTERVAL = 100;
    private static final int REGEN_INTERVAL = 20;
    /** Game time of the last fight of each guard, by entity id. Transient; a guard without an entry may regenerate. */
    private static final Int2LongOpenHashMap LAST_COMBAT = new Int2LongOpenHashMap();

    private GuardHealth() {}

    /** Sets the base value of max health to the configured one and scales the health by the same ratio, once. */
    public static void sync(Guard guard) {
        if (!guard.isAlive()) return;
        AttributeInstance attribute = guard.getAttribute(Attributes.MAX_HEALTH);
        if (attribute == null) return;
        boolean hard = guard.level().getDifficulty() == Difficulty.HARD;
        double desired = HealthSync.desired(GarrisonConfig.GUARD_HEALTH.get(), GarrisonConfig.GUARD_HEALTH_HARD_BONUS.get(), hard);
        double base = attribute.getBaseValue();
        if (!HealthSync.differs(base, desired)) return;
        // Ratio from the real maximum, so other modifiers on max health stay and count.
        double ratio = HealthSync.ratio(guard.getHealth(), guard.getMaxHealth());
        attribute.setBaseValue(desired);
        guard.setHealth((float) HealthSync.scaled(ratio, guard.getMaxHealth()));
    }

    @SubscribeEvent
    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Guard guard)) return;
        sync(guard);
    }

    @SubscribeEvent
    static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Guard guard)) return;
        LAST_COMBAT.remove(guard.getId());
    }

    @SubscribeEvent
    static void onTick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof Guard guard) || !(guard.level() instanceof ServerLevel level) || !guard.isAlive()) return;
        if (guard.tickCount % SYNC_INTERVAL == 0) sync(guard);
        if (guard.tickCount % REGEN_INTERVAL != 0) return;
        long now = level.getGameTime();
        if (guard.getTarget() != null && guard.getTarget().isAlive()) LAST_COMBAT.put(guard.getId(), now);
        int interval = GarrisonConfig.REGEN_INTERVAL_SECONDS.get();
        if (interval <= 0 || guard.getHealth() >= guard.getMaxHealth()) return;
        if (guard.tickCount % (interval * REGEN_INTERVAL) != 0) return;
        long last = LAST_COMBAT.containsKey(guard.getId()) ? LAST_COMBAT.get(guard.getId()) : Long.MIN_VALUE / 2;
        if (RecoveryRule.ready(now, last, GarrisonConfig.REGEN_DELAY_SECONDS.get())) guard.heal(1.0f);
    }

    @SubscribeEvent
    static void onDamage(LivingDamageEvent.Post event) {
        long now = event.getEntity().level().getGameTime();
        if (event.getEntity() instanceof Guard victim) LAST_COMBAT.put(victim.getId(), now);
        Entity attacker = event.getSource().getEntity();
        if (attacker instanceof Guard guard) LAST_COMBAT.put(guard.getId(), now);
    }

    /** For tests: marks the guard as fighting at the current game time. */
    public static void touch(Guard guard) {
        LAST_COMBAT.put(guard.getId(), guard.level().getGameTime());
    }
}
