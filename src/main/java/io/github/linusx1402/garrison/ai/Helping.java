package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Calls free home and area guards of a settlement to a fight (see {@link HelpRules}). Event driven, never a tick scan.
 *
 * <p>The cap and the cooldown are per fight: enemies within {@link #FIGHT_RADIUS} of the threat belong to one fight. The
 * cap limits only the calls made here; the base mod's own alert of nearby guards (HurtByTargetGoal) is untouched.
 * A call sets no target: the help trip does that, and {@link DutyState#mayTarget} lets that one threat past the chase limit.
 */
public final class Helping {
    /** Enemies this close to the threat count as the same fight. */
    static final double FIGHT_RADIUS = 12.0;
    private static final long KEEP_TICKS = 2400;
    private static final int KEEP_MAX = 256;
    /** Per level key (never the level itself, so a stopped server's level is not kept alive). */
    private static final Map<ResourceKey<Level>, Recent> RECENT = new HashMap<>();

    private Helping() {}

    /** Cooldown state of one level. */
    static final class Recent {
        final Map<ThreatKey, Long> threats = new HashMap<>();
        final List<FightCall> fights = new ArrayList<>();
    }

    record ThreatKey(UUID settlement, UUID threat) {}

    record FightCall(UUID settlement, BlockPos pos, long tick) {}

    /** Called when {@code victim} (a guard or villager of a settlement) is about to be fought by {@code threat}. */
    public static void onThreat(ServerLevel level, LivingEntity victim, LivingEntity threat) {
        if (!GarrisonConfig.HELP_ENABLED.get()) return;
        if (!(threat instanceof Enemy) || !threat.isAlive() || friendly(threat)) return;
        GarrisonData data = GarrisonData.get(level.getServer());
        Settlement settlement = settlementOf(level, data, victim);
        if (settlement == null) return;
        UUID home = settlement.id();
        long now = level.getGameTime();
        Recent recent = RECENT.computeIfAbsent(level.dimension(), k -> new Recent());
        int cooldown = GarrisonConfig.HELP_COOLDOWN_TICKS.get();
        ThreatKey key = new ThreatKey(home, threat.getUUID());
        Long next = recent.threats.get(key);
        if (next != null && !HelpRules.cooldownPassed(now, next)) return;
        BlockPos at = threat.blockPosition();
        for (FightCall f : recent.fights) {
            if (f.settlement().equals(home) && now - f.tick() < cooldown && horizontal(f.pos(), at) <= FIGHT_RADIUS) return;
        }
        // From here the cooldown runs, even when nobody can come.
        prune(recent, now);
        recent.threats.put(key, now + cooldown);
        recent.fights.add(new FightCall(home, at, now));

        int range = GarrisonConfig.HELP_RANGE.get();
        List<Guard> nearby = level.getEntitiesOfClass(Guard.class, new AABB(at).inflate(range, 64, range),
                g -> g != victim && g.isAlive() && g.level() == level && !RetreatState.isRetreating(g)
                        && Memberships.isMemberOf(g.getData(ModAttachments.GUARD_DUTY), settlement.id())
                        && HelpRules.withinRange(horizontal(g.blockPosition(), at), range));
        if (nearby.isEmpty()) return;

        List<LivingEntity> enemies = level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(FIGHT_RADIUS),
                e -> e instanceof Enemy && e.isAlive() && horizontal(e.blockPosition(), at) <= FIGHT_RADIUS);
        int engaged = 0;
        List<Guard> candidates = new ArrayList<>();
        for (Guard seat : nearby) {
            boolean fightsFromSeat = Seats.isGunner(seat) && seat.getTarget() != null && enemies.contains(seat.getTarget());
            // A guard on the back seat never makes the camel travel: it fights what comes into reach, and a call that reaches it
            // goes to the driver (the guard in front), once.
            Guard g = Seats.isGunner(seat) ? Seats.driver(seat.getVehicle()).orElse(null) : seat;
            if (g == null) continue;
            if (g != seat && (!g.isAlive() || nearby.contains(g) || candidates.contains(g))) {
                if (fightsFromSeat) engaged++;
                continue;
            }
            DutyState state = DutyState.of(g);
            LivingEntity target = g.getTarget();
            boolean fights = fightsFromSeat || target != null && enemies.contains(target);
            HelpCall call = state.help(g);
            boolean answering = false;
            if (call != null && level.getEntity(call.threat()) instanceof LivingEntity t) {
                answering = t instanceof Enemy && horizontal(t.blockPosition(), at) <= FIGHT_RADIUS;
            }
            if (fights || answering) {
                engaged++;
                continue;
            }
            boolean ok = HelpRules.mayAnswer(g.getData(ModAttachments.GUARD_DUTY).role(), g.isFollowing(),
                    DutyState.isHoldingForLeader(g), target != null, state.isAway(), state.isReturning(), true)
                    && (!g.isPassenger() || Mounts.ridesOwnMount(g)) && !RetreatState.isRetreating(g);
            if (ok) candidates.add(g);
        }
        int needed = HelpRules.helpersWanted(Math.max(1, enemies.size()), GarrisonConfig.HELP_MAX_HELPERS.get()) - engaged;
        if (needed <= 0) return;
        candidates.sort(Comparator.comparingDouble(g -> g.distanceToSqr(threat)));
        HelpCall call = new HelpCall(threat.getUUID(), at, now + GarrisonConfig.HELP_DURATION_TICKS.get());
        for (int i = 0; i < Math.min(needed, candidates.size()); i++) DutyState.of(candidates.get(i)).answer(call, candidates.get(i).blockPosition());
    }

    private static boolean friendly(LivingEntity e) {
        return e instanceof Player || e instanceof AbstractVillager || e instanceof IronGolem || e instanceof Guard;
    }

    private static @Nullable Settlement settlementOf(ServerLevel level, GarrisonData data, LivingEntity victim) {
        if (victim instanceof Guard guard) return Memberships.settlementOf(data, guard.getData(ModAttachments.GUARD_DUTY)).orElse(null);
        if (!(victim instanceof Villager)) return null;
        int radius = GarrisonConfig.SETTLEMENT_RADIUS.get();
        Settlement best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Settlement s : data.settlements()) {
            if (!s.dimension().equals(level.dimension())) continue;
            double d = s.horizontalDistance(victim.blockPosition());
            if (d <= radius && d < bestDistance) {
                best = s;
                bestDistance = d;
            }
        }
        return best;
    }

    private static double horizontal(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static void prune(Recent recent, long now) {
        recent.threats.values().removeIf(next -> now - next > KEEP_TICKS);
        recent.fights.removeIf(f -> now - f.tick() > KEEP_TICKS);
        while (recent.threats.size() > KEEP_MAX) recent.threats.remove(recent.threats.keySet().iterator().next());
        while (recent.fights.size() > KEEP_MAX) recent.fights.removeFirst();
    }

    /** Forgets all cooldowns (tests, and when the server stops). */
    public static void reset() {
        RECENT.clear();
    }

    @EventBusSubscriber(modid = GarrisonMod.MOD_ID)
    static final class Lifecycle {
        private Lifecycle() {}

        @SubscribeEvent
        static void onStopped(ServerStoppedEvent event) {
            reset();
        }
    }
}
