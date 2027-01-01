package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.CasterFocusRules;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Some guards of a fighting group go for witches and evokers, so the rest is poisoned less. Claims are transient: one per
 * guard, freed on death, unload, dimension change, retreat, lost sight, a dead caster and when a target change is refused.
 * Server thread only. See {@link CasterFocusGoal} for the scan and the re-apply.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class CasterFocus {
    public static final TagKey<EntityType<?>> PRIORITY = TagKey.create(Registries.ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "priority_targets"));
    public static final TagKey<EntityType<?>> LOW_PRIORITY = TagKey.create(Registries.ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "low_priority_targets"));

    /** One guard's claim on one caster. */
    static final class Claim {
        final UUID caster;
        long expires;
        long pausedUntil;
        long lastSeen;

        Claim(UUID caster, long now) {
            this.caster = caster;
            this.expires = now + CasterFocusRules.CLAIM_TTL;
            this.lastSeen = now;
        }
    }

    /** By guard uuid. */
    private static final Map<UUID, Claim> CLAIMS = new HashMap<>();
    /** By guard uuid: no new claim before this game time. */
    private static final Map<UUID, Long> COOLDOWN = new HashMap<>();

    private CasterFocus() {}

    static boolean enabled() {
        return GarrisonConfig.CASTER_FOCUS.get();
    }

    public static void install(Guard guard) {
        // On the target selector, flagless: it ticks after HurtByTargetGoal's takeover of the same selector tick and before the
        // goal selector, so the attack goals never see the target the takeover cleared.
        guard.targetSelector.addGoal(0, new CasterFocusGoal(guard));
    }

    /** The guard has a live, unpaused claim. */
    public static boolean holds(Guard guard) {
        if (!enabled()) return false;
        Claim c = CLAIMS.get(guard.getUUID());
        long now = guard.level().getGameTime();
        return c != null && c.pausedUntil <= now && c.expires >= now;
    }

    /**
     * A focusing guard keeps its caster: refuses any other new target except a close, non-vex enemy that just hit it.
     * Runs inside LivingChangeTargetEvent: reads only, never sets a target.
     */
    public static boolean vetoes(Guard guard, LivingEntity newTarget) {
        if (!holds(guard)) return false;
        Claim c = CLAIMS.get(guard.getUUID());
        if (newTarget.getUUID().equals(c.caster)) return false;
        return closeHitter(guard, c.caster) != newTarget;
    }

    /** Drops the guard's claim. */
    public static void release(Guard guard) {
        if (!enabled()) return;
        drop(guard.getUUID(), guard.level().getGameTime(), 0);
    }

    /** An enemy within self defence range that hit the guard just now (never the caster, never a vex, never a guard of its own side whose arrow went astray), or null. */
    static @Nullable LivingEntity closeHitter(Guard guard, UUID caster) {
        LivingEntity hitter = guard.getLastHurtByMob();
        if (hitter == null || !hitter.isAlive() || hitter.getUUID().equals(caster)) return null;
        if (hitter instanceof Guard other && CasterFocusGoal.sameSide(guard, other)) return null;
        int since = guard.tickCount - guard.getLastHurtByMobTimestamp();
        return CasterFocusRules.shouldPause(guard.distanceTo(hitter), since, hitter.is(LOW_PRIORITY)) ? hitter : null;
    }

    static @Nullable Claim claim(Guard guard) {
        return CLAIMS.get(guard.getUUID());
    }

    static Claim claim(Guard guard, UUID caster, long now) {
        Claim c = new Claim(caster, now);
        CLAIMS.put(guard.getUUID(), c);
        return c;
    }

    static boolean coolingDown(Guard guard, long now) {
        Long until = COOLDOWN.get(guard.getUUID());
        return until != null && until > now;
    }

    /** Frees a claim, optionally with a cooldown before the guard may claim again. Never gated by the config, so nothing leaks. */
    static void drop(UUID guard, long now, int cooldown) {
        CLAIMS.remove(guard);
        if (cooldown > 0) COOLDOWN.put(guard, now + cooldown);
        else if (COOLDOWN.get(guard) != null && COOLDOWN.get(guard) <= now) COOLDOWN.remove(guard);
    }

    /** Guards that unload, die or change dimension leave their level first. */
    @SubscribeEvent
    static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Guard guard)) return;
        CLAIMS.remove(guard.getUUID());
        COOLDOWN.remove(guard.getUUID());
    }

    @SubscribeEvent
    static void onServerStopping(ServerStoppingEvent event) {
        CLAIMS.clear();
        COOLDOWN.clear();
    }

    /** For tests. */
    static int claimCount() {
        return CLAIMS.size();
    }
}
