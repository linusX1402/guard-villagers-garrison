package io.github.linusx1402.garrison.reputation;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Activity;
import io.github.linusx1402.garrison.model.LogKind;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.RaidReward;
import io.github.linusx1402.garrison.settlement.SettlementDetector;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ReputationEventHandler;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.MobSplitEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;
import tallestegg.guardvillagers.common.entities.Guard;

/** Feeds vanilla and NeoForge events into {@link ReputationService}. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class ReputationEvents {
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Spawners are the only endless mob source a survival player can reach, so their mobs earn nothing. Commands,
     * spawn eggs and dispensers (which only spawn from eggs) need cheats or creative and are left alone.
     */
    private static final Set<EntitySpawnReason> UNEARNED_SPAWNS = EnumSet.of(
            EntitySpawnReason.SPAWNER, EntitySpawnReason.TRIAL_SPAWNER);

    private record Seen(UUID player, String kind) {}

    /** Last game tick at which a (player, kind) pair was handled. Bounded by players times kinds. */
    private static final Map<Seen, Long> LAST_SEEN = new HashMap<>();

    /** Cured villagers waiting for their conversion event, which names the zombie villager they came from. */
    private static final Map<Entity, ServerPlayer> PENDING_CURES = new java.util.WeakHashMap<>();

    private ReputationEvents() {}

    /** Called from the {@code ServerLevel.onReputationEvent} mixin. Never throws: vanilla must run on regardless. */
    public static void onReputationEvent(ServerLevel level, ReputationEventType type, Entity source, ReputationEventHandler target) {
        try {
            if (!(source instanceof ServerPlayer player)) return;
            if (type == ReputationEventType.TRADE) {
                reward(player, Activity.TRADE, target, level);
            } else if (type == ReputationEventType.ZOMBIE_VILLAGER_CURED) {
                // Paid in onConversion, which knows the real source; the cure event fires first.
                if (target instanceof Entity villager) PENDING_CURES.put(villager, player);
            } else if (type == ReputationEventType.VILLAGER_HURT) {
                crime(player, type.toString(), GarrisonConfig.PENALTY_HURT.get(), LogKind.HURT_VILLAGER, target);
            } else if (type == ReputationEventType.VILLAGER_KILLED) {
                // Reported once per witness; the dedupe turns that into one penalty.
                crime(player, type.toString(), GarrisonConfig.PENALTY_KILL.get(), LogKind.KILL_VILLAGER, target);
            }
        } catch (RuntimeException e) {
            LOGGER.error("Garrison could not process reputation event {}", type, e);
        }
    }

    private static void reward(ServerPlayer player, Activity activity, ReputationEventHandler target, ServerLevel level) {
        if (!firstThisTick(player, activity.name())) return;
        BlockPos at = target instanceof Entity e ? e.blockPosition() : player.blockPosition();
        ReputationService.reward(player, activity, settlementAt(level, at));
    }

    private static void crime(ServerPlayer player, String kind, double penalty, LogKind logKind, Object victim) {
        if (!firstThisTick(player, kind)) return;
        Optional<UUID> settlement = Optional.empty();
        if (logKind != null && victim instanceof Entity e && e.level() instanceof ServerLevel level && ReputationService.isEligible(player)) {
            settlement = settlementAt(level, e.blockPosition());
        }
        ReputationService.penalize(player, penalty, settlement, logKind);
    }

    private static boolean firstThisTick(ServerPlayer player, String kind) {
        long now = player.level().getGameTime();
        Long previous = LAST_SEEN.put(new Seen(player.getUUID(), kind), now);
        return previous == null || previous != now;
    }

    /** Registers the village on the way: one without guards and without a board is not known yet, but it counts. */
    private static Optional<UUID> settlementAt(ServerLevel level, BlockPos pos) {
        return SettlementDetector.findOrRegister(level, pos).map(Settlement::id);
    }

    @SubscribeEvent
    static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        // getEntity is the shooter for projectiles, so ranged kills are credited too.
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        LivingEntity dead = event.getEntity();
        try {
            if (dead instanceof Guard guard) {
                if (blacklistedFighter(level, player, guard)) return;
                crime(player, "guard_killed", GarrisonConfig.PENALTY_KILL.get(), LogKind.KILL_GUARD, dead);
            } else if (isEarnedHostileKill(level, dead)) {
                Optional<UUID> settlement = settlementAt(level, dead.blockPosition());
                if (settlement.isPresent()) ReputationService.reward(player, Activity.HOSTILE_KILL, settlement);
            }
        } catch (RuntimeException e) {
            LOGGER.error("Garrison could not process a kill", e);
        }
    }

    static boolean isEarnedHostileKill(ServerLevel level, LivingEntity dead) {
        if (!(dead instanceof Mob mob) || !(dead instanceof Enemy)) return false;
        if (isUnearned(mob)) return false;
        EntitySpawnReason reason = mob.getSpawnType();
        if (reason != null && UNEARNED_SPAWNS.contains(reason)) return false;
        // Raid members are paid by the raid reward. Raid.removeFromRaid already cleared the raider's own raid
        // link by the time the death event fires, so the raid at its position counts as well.
        return !(dead instanceof Raider raider && (raider.hasRaid() || level.getRaidAt(dead.blockPosition()) != null));
    }

    static boolean isUnearned(Mob mob) {
        return mob.getData(ModAttachments.UNEARNED);
    }

    static void markUnearned(Mob mob) {
        mob.setData(ModAttachments.UNEARNED, Boolean.TRUE);
    }

    /** Fires for every spawn route, also for spawners with custom entity data, which skip Mob.finalizeSpawn. */
    @SubscribeEvent
    static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (UNEARNED_SPAWNS.contains(event.getSpawnType())) markUnearned(event.getEntity());
    }

    /** NeoForge copies attachments on conversion; this covers the cases where that copy comes too late. */
    @SubscribeEvent
    static void onConversion(LivingConversionEvent.Post event) {
        ServerPlayer curer = PENDING_CURES.remove(event.getOutcome());
        boolean unearned = event.getEntity() instanceof Mob from && isUnearned(from);
        if (unearned && event.getOutcome() instanceof Mob to) markUnearned(to);
        if (curer != null && !unearned && event.getOutcome() instanceof ReputationEventHandler villager
                && event.getOutcome().level() instanceof ServerLevel level) {
            try {
                reward(curer, Activity.CURE, villager, level);
            } catch (RuntimeException e) {
                LOGGER.error("Garrison could not process a cure", e);
            }
        }
    }

    /** Slime and magma cube children are as farmable as their parent. */
    @SubscribeEvent
    static void onSplit(MobSplitEvent event) {
        if (isUnearned(event.getParent())) event.getChildren().forEach(ReputationEvents::markUnearned);
    }

    /**
     * True when PvP is on and the player is blacklisted in the settlement the guard is a member of: that player is an
     * enemy there, so hurting or killing its guard costs no reputation. Other victims are not affected.
     */
    static boolean blacklistedFighter(ServerLevel level, ServerPlayer player, Guard guard) {
        if (!level.isPvpAllowed()) return false;
        GarrisonData data = GarrisonData.get(level.getServer());
        return io.github.linusx1402.garrison.settlement.Memberships.actingSettlement(data, guard)
                .filter(s -> data.access(s.id()).blacklist().contains(player.getUUID())).isPresent();
    }

    @SubscribeEvent
    static void onGuardHurt(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof Guard guard)) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        if (!(guard.level() instanceof ServerLevel level) || !blacklistedFighter(level, player, guard)) {
            crime(player, "guard_hurt", GarrisonConfig.PENALTY_HURT.get(), null, null);
        }
        io.github.linusx1402.garrison.ai.Outlaws.onGuardHurt(player, guard);
    }

    /**
     * Called by {@code RaidWinMixin} right after vanilla awards the win to a hero. The reward depends on the raid's
     * Bad Omen level; the raid is handed over because the player may be far from it. Vanilla awards the stat once per
     * hero per raid, so this pays exactly once.
     */
    public static void onRaidWin(ServerPlayer player, Raid raid) {
        double amount = RaidReward.amount(raid.getRaidOmenLevel(), GarrisonConfig.REWARD_RAID_FIRST.get(),
                GarrisonConfig.REWARD_RAID_PER_LEVEL.get());
        ServerLevel level = player.level();
        Optional<UUID> settlement = settlementAt(level, player.blockPosition());
        if (settlement.isEmpty()) settlement = settlementAt(level, raid.getCenter());
        ReputationService.reward(player, Activity.RAID, settlement, amount);
    }

    /** Keeps the name used for trust by name current, and takes it away from older accounts that held it. */
    @SubscribeEvent
    static void onLogin(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            GarrisonData.get(player.level().getServer()).recordName(player.getUUID(), player.getGameProfile().name());
        }
    }

    @SubscribeEvent
    static void onServerStopped(ServerStoppedEvent event) {
        io.github.linusx1402.garrison.ai.MountedDutyCheck.clearCache();
        PENDING_CURES.clear();
        LAST_SEEN.clear();
    }
}
