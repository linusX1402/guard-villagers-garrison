package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The goat horn call. A guard with a horn that takes a new target in a serious fight (see {@link HornRules}) holds its
 * target change, stops, faces the enemy and blows ({@link HornGoal}); the blow calls free guards from up to
 * {@code horn.range} blocks with a {@link HelpCall} that carries that range; then the blower charges. All state is transient.
 */
public final class HornCall {
    public static final TagKey<EntityType<?>> STRONG_ENEMIES =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "strong_enemies"));
    /** Ticks a horn call lasts for its helpers, enough to cross 96 blocks. */
    public static final int CALL_TICKS = 1200;
    /** Ticks after the blow in which the blower's target change passes. */
    private static final int DONE_TICKS = 200;
    /** Next allowed blow per settlement (a guard without one: per guard). */
    private static final Map<UUID, Long> NEXT = new HashMap<>();

    private HornCall() {}

    public static void reset() {
        NEXT.clear();
    }

    /** True when the target change of {@code guard} must be held back: it begins to blow now, or is blowing. */
    public static boolean intercept(ServerLevel level, Guard guard, LivingEntity target) {
        if (!GarrisonConfig.HORN_ENABLED.get()) return false;
        DutyState state = DutyState.of(guard);
        long now = level.getGameTime();
        if (state.hornTarget() != null) {
            // A hit during the blow: the attacker is fought now, the blow ends (its goal stops with the target gone).
            boolean hitDuringBlow = state.hornBlowing() && target == guard.getLastHurtByMob() && guard.tickCount - guard.getLastHurtByMobTimestamp() <= now - state.hornStart();
            if (!hitDuringBlow && now - state.hornStart() <= HornRules.HOLD_TICKS) return true;
            state.endHorn(); // a hit, or the goal never ran (or died): do not hold targets forever
            if (hitDuringBlow) return false;
        }
        if (guard.getTarget() != null) return false; // a fight that is running is looked at by {@link #watch}
        if (!(target instanceof Enemy) || !target.isAlive()) return false;
        return begin(level, guard, target);
    }

    /**
     * Looks at the fight of a guard that carries a horn (called every {@link HornRules#WATCH_INTERVAL} ticks, cheap for the rest):
     * true when it starts its horn now ({@link HornGoal} takes over).
     */
    static boolean watch(ServerLevel level, Guard guard) {
        if (!GarrisonConfig.HORN_ENABLED.get()) return false;
        LivingEntity target = guard.getTarget();
        if (target == null && guard.getLastHurtByMob() != null && guard.tickCount - guard.getLastHurtByMobTimestamp() < HornRules.HURT_TICKS) target = guard.getLastHurtByMob();
        if (target == null || !(target instanceof Enemy) || !target.isAlive() || DutyState.of(guard).hornTarget() != null) return false;
        return begin(level, guard, target);
    }

    /** The shared checks of a new horn: true (and the horn is started, the cooldown used) when the guard should blow for {@code target}. */
    private static boolean begin(ServerLevel level, Guard guard, LivingEntity target) {
        DutyState state = DutyState.of(guard);
        long now = level.getGameTime();
        if (state.hornPaused(now) || state.hornDoneFor(target.getUUID(), now) || state.help(guard) != null || GuardHorns.find(guard) == null) return false;
        // Badly hurt guards use the normal retreat.
        if (guard.getHealth() <= guard.getMaxHealth() * (GarrisonConfig.RETREAT_BELOW_PERCENT.get() + 10) / 100.0F) return false;
        // Only for a target it may really fight (after every veto and its duty zone): else the village comes for nothing.
        if (DutyEvents.refuses(guard, target)) return false;
        UUID key = cooldownKey(level, guard);
        Long next = NEXT.get(key);
        boolean cooled = next == null || HelpRules.cooldownPassed(now, next);
        boolean away = RetreatState.isRetreating(guard) || RavagerEvadeGoal.isEvading(guard);
        if (!cooled || away || Seats.isGunner(guard)) return false;
        boolean strong = target.is(STRONG_ENEMIES);
        int enemies = strong ? HornRules.MIN_ENEMIES : (int) enemiesNear(level, guard, target, HornRules.COUNT_RADIUS).stream().filter(e -> counts(guard, e)).count();
        if (!HornRules.mayBlow(HornRules.serious(enemies, strong), away, false, cooled)) return false;
        NEXT.put(key, now + GarrisonConfig.HORN_COOLDOWN_TICKS.get());
        state.startHorn(target.getUUID(), now);
        return true;
    }

    /** A horn that was given up does not use up the settlement's cooldown. */
    static void refund(ServerLevel level, Guard guard) {
        NEXT.remove(cooldownKey(level, guard));
    }

    /** Living enemies within {@code radius} of the guard or of its target. */
    static List<LivingEntity> enemiesNear(ServerLevel level, Guard guard, LivingEntity target, double radius) {
        List<LivingEntity> found = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, guard.getBoundingBox().inflate(radius),
                e -> e instanceof Enemy && e.isAlive() && e.distanceTo(guard) <= radius));
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(radius),
                e -> e instanceof Enemy && e.isAlive() && e.distanceTo(target) <= radius)) {
            if (!found.contains(e)) found.add(e);
        }
        return found;
    }

    private static boolean counts(Guard guard, LivingEntity enemy) {
        boolean afterDefenders = enemy instanceof net.minecraft.world.entity.Mob mob
                && (mob.getTarget() instanceof Guard || mob.getTarget() instanceof net.minecraft.world.entity.npc.villager.AbstractVillager);
        return HornRules.counts(afterDefenders, guard.hasLineOfSight(enemy));
    }

    private static UUID cooldownKey(ServerLevel level, Guard guard) {
        return Memberships.settlementOf(GarrisonData.get(level.getServer()), guard.getData(ModAttachments.GUARD_DUTY))
                .map(Settlement::id).orElse(guard.getUUID());
    }

    /** The sound and the game event of the horn, then the call to the guards. Returns how many were called. */
    public static int blow(ServerLevel level, Guard blower, LivingEntity target, @Nullable ItemStack horn) {
        Instrument instrument = horn == null ? null : GuardHorns.instrumentOf(horn, level.registryAccess());
        if (instrument != null) {
            level.playSound(null, blower, instrument.soundEvent().value(), SoundSource.RECORDS, instrument.range() / 16.0F, 1.0F);
        }
        level.gameEvent(GameEvent.INSTRUMENT_PLAY, blower.position(), GameEvent.Context.of(blower));
        List<Guard> called = callHelpers(level, blower, target);
        if (horn != null) giveEffects(level, blower, called, instrument == null ? null : level.registryAccess().lookupOrThrow(Registries.INSTRUMENT).getResourceKey(instrument).orElse(null));
        return called.size();
    }

    /** The horn buff for the blower, the called guards (with riders on their mount) and the related guards within {@link HornEffects#NEAR_RADIUS}. */
    static void giveEffects(ServerLevel level, Guard blower, List<Guard> called, @Nullable ResourceKey<Instrument> horn) {
        if (!GarrisonConfig.HORN_EFFECTS.get()) return;
        int ticks = GarrisonConfig.HORN_EFFECT_SECONDS.get() * 20;
        List<HornEffects.Buff> buffs = HornEffects.of(horn);
        java.util.Set<Guard> who = new java.util.LinkedHashSet<>();
        who.add(blower);
        who.addAll(called);
        GuardDuty mine = blower.getData(ModAttachments.GUARD_DUTY);
        Settlement settlement = Memberships.settlementOf(GarrisonData.get(level.getServer()), mine).orElse(null);
        double r = HornEffects.NEAR_RADIUS;
        for (Guard g : level.getEntitiesOfClass(Guard.class, blower.getBoundingBox().inflate(r), g -> g.isAlive() && g.distanceTo(blower) <= r)) {
            if (relatedTo(settlement, mine, g)) who.add(g);
        }
        for (Guard g : List.copyOf(who)) {
            if (g.getRootVehicle() == g) continue;
            for (net.minecraft.world.entity.Entity rider : g.getRootVehicle().getPassengers()) if (rider instanceof Guard other) who.add(other);
        }
        for (Guard g : who) if (g.isAlive()) HornEffects.give(g, buffs, ticks);
    }

    private static boolean relatedTo(@Nullable Settlement settlement, GuardDuty mine, Guard g) {
        GuardDuty duty = g.getData(ModAttachments.GUARD_DUTY);
        boolean stray = !duty.membership().isMember() && duty.commander().isEmpty();
        boolean sameOwner = mine.commander().isPresent() && mine.commander().equals(duty.commander());
        return HornRules.related(settlement != null && Memberships.isMemberOf(duty, settlement.id()), settlement != null, sameOwner, stray);
    }

    /** Calls the free guards within the horn range; the nearest ones, at most {@code horn.maxHelpers}. */
    static List<Guard> callHelpers(ServerLevel level, Guard blower, LivingEntity target) {
        GarrisonData data = GarrisonData.get(level.getServer());
        GuardDuty mine = blower.getData(ModAttachments.GUARD_DUTY);
        Settlement settlement = Memberships.settlementOf(data, mine).orElse(null);
        int range = GarrisonConfig.HORN_RANGE.get();
        List<Guard> nearby = level.getEntitiesOfClass(Guard.class, blower.getBoundingBox().inflate(range, 64, range),
                g -> g != blower && g.isAlive() && !g.isNoAi() && g.level() == level && DutyZone.horizontal(g.blockPosition(), blower.blockPosition()) <= range);
        List<Guard> candidates = new ArrayList<>();
        for (Guard seat : nearby) {
            Guard g = Seats.isGunner(seat) ? Seats.driver(seat.getVehicle()).orElse(null) : seat;
            if (g == null || g == blower || !g.isAlive() || candidates.contains(g) || g.getRootVehicle() == blower.getRootVehicle()) continue;
            if (g.isPassenger() && !Mounts.ridesOwnMount(g)) continue;
            GuardDuty duty = g.getData(ModAttachments.GUARD_DUTY);
            boolean stray = !duty.membership().isMember() && duty.commander().isEmpty();
            boolean sameOwner = mine.commander().isPresent() && mine.commander().equals(duty.commander());
            boolean related = HornRules.related(settlement != null && Memberships.isMemberOf(duty, settlement.id()), settlement != null, sameOwner, stray);
            DutyState state = DutyState.of(g);
            if (HornRules.mayAnswer(duty.role(), g.isFollowing(), DutyState.isHoldingForLeader(g), g.getTarget() != null,
                    state.help(g) != null, RetreatState.isRetreating(g), related)) {
                candidates.add(g);
            }
        }
        candidates.sort(Comparator.comparingDouble(g -> g.distanceToSqr(blower)));
        int count = Math.min(candidates.size(), GarrisonConfig.HORN_MAX_HELPERS.get());
        HelpCall call = new HelpCall(target.getUUID(), target.blockPosition(), level.getGameTime() + CALL_TICKS, range);
        for (int i = 0; i < count; i++) DutyState.of(candidates.get(i)).answer(call, candidates.get(i).blockPosition());
        return List.copyOf(candidates.subList(0, count));
    }
}
