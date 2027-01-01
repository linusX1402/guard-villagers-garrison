package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.TargetRules;
import io.github.linusx1402.garrison.rules.TargetRules.Cand;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Picks the target of a guard in a fight. Lives on the target selector, flagless and always running, last in order:
 * <ul>
 * <li>every tick it puts the held target back when vanilla's HurtByTargetGoal took it over (the stopped target goal sets
 * null) and the switching rules say "keep it": the attack goals, which tick after the selector, never see null;</li>
 * <li>once a second it compares the enemies in range and switches by {@link TargetRules}.</li>
 * </ul>
 * It never nulls a target itself, and it forgets the held target after a deliberate clear.
 */
final class TargetingGoal extends Goal {
    static final TagKey<EntityType<?>> LOW_PRIORITY =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "low_priority_targets"));
    private static final int PAUSE_TICKS = 40;
    /** Ticks between two looks for an enemy that hits the guard from within its reach. */
    private static final int REACH_CHECK = 4;
    /** HurtByTargetGoal only checks on every other tick: a hit this recent makes a null target its work. */
    private static final int FRESH_HIT = 2;
    private static final double SCAN_EXTRA = 8;

    private final Guard guard;
    private @Nullable LivingEntity held;
    private @Nullable LivingEntity lastSeen;
    private int heldSince;
    private int pauseUntil;
    private boolean applying;

    TargetingGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.noneOf(Flag.class));
    }

    @Override
    public boolean canUse() {
        return GarrisonConfig.TARGET_SWITCHING.get() && guard.level() instanceof ServerLevel && guard.isAlive();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    void forget() {
        held = null;
        lastSeen = null;
    }

    private boolean paused() {
        return RetreatState.isRetreating(guard) || CasterFocus.holds(guard) || PotionDrinks.isDrinking(guard)
                || MainHandMeal.isEating(guard);
    }

    /** Still a legal target of the guard: alive, attackable and not beyond its leash. */
    private boolean valid(@Nullable LivingEntity e) {
        if (e == null || !e.isAlive() || e.isRemoved() || e.level() != guard.level() || !guard.canAttack(e)) return false;
        DutyState state = DutyState.of(guard);
        DutyZone zone = state.activeZone(guard);
        return zone == null || state.mayTarget(guard, zone, e);
    }

    @Override
    public void tick() {
        LivingEntity cur = guard.getTarget();
        if (cur == null) {
            if (held != null && !restore()) held = null;
            cur = guard.getTarget();
        }
        if (cur != lastSeen) {
            lastSeen = cur;
            heldSince = guard.tickCount;
        }
        held = cur != null ? cur : held;
        if (cur == null) {
            held = null;
            return;
        }
        if (!paused() && (guard.tickCount + guard.getId()) % REACH_CHECK == 0) {
            LivingEntity hitter = hitterInReach(cur);
            if (hitter != null) {
                change(hitter);
                return;
            }
        }
        if (paused() || guard.tickCount < pauseUntil || (guard.tickCount + guard.getId()) % TargetRules.RECHECK != 0) return;
        recheck(cur);
    }

    /** The nearest enemy that hits this melee guard from within its reach while the target is out of reach; null if there is none. */
    private @Nullable LivingEntity hitterInReach(LivingEntity cur) {
        int ts = guard.getLastHurtByMobTimestamp();
        if (ts == 0 || guard.tickCount - ts > TargetRules.HIT_WINDOW || DutyState.holdsRanged(guard) || inReach(cur)) return null;
        double reach = DutyState.weaponReach(guard);
        LivingEntity best = null;
        for (LivingEntity e : guard.level().getEntitiesOfClass(LivingEntity.class, guard.getBoundingBox().inflate(reach), this::candidate)) {
            if (e == cur || !TargetRules.fightsHitterInReach(false, cur.is(LOW_PRIORITY), inReach(e), cand(e, false, reach))) continue;
            if (best == null || guard.distanceToSqr(e) < guard.distanceToSqr(best)) best = e;
        }
        return best;
    }

    private boolean inReach(LivingEntity e) {
        return guard.isWithinMeleeAttackRange(e) || SpearStab.holdsSpear(guard) && SpearStab.reaches(guard, e);
    }

    /** True when the held target is back. Only after a hit took the target over: other losses are vanilla's call. */
    private boolean restore() {
        LivingEntity target = held;
        if (!valid(target) || paused()) return false;
        int ts = guard.getLastHurtByMobTimestamp();
        if (ts == 0 || guard.tickCount - ts > FRESH_HIT) return false;
        applying = true;
        try {
            guard.setTarget(target);
        } finally {
            applying = false;
        }
        return guard.getTarget() == target;
    }

    private void recheck(LivingEntity cur) {
        boolean ranged = DutyState.holdsRanged(guard);
        double reach = DutyState.weaponReach(guard);
        List<LivingEntity> found = guard.level().getEntitiesOfClass(LivingEntity.class,
                guard.getBoundingBox().inflate(reach + SCAN_EXTRA), this::candidate);
        List<Cand> cands = new ArrayList<>();
        Cand curCand = null;
        for (LivingEntity e : found) {
            Cand c = cand(e, ranged, reach);
            cands.add(c);
            if (e == cur) curCand = c;
        }
        if (curCand == null) {
            curCand = cand(cur, ranged, reach);
            cands.add(curCand);
        }
        Cand best = TargetRules.best(cands);
        int heldTicks = guard.tickCount - heldSince;
        boolean switchNow = ranged ? TargetRules.shouldSwitchRanged(heldTicks, curCand, best)
                : TargetRules.shouldSwitchMelee(heldTicks, curCand, best, reach);
        if (!switchNow || best == null || best.id() == cur.getId()) return;
        LivingEntity next = guard.level().getEntity(best.id()) instanceof LivingEntity l ? l : null;
        if (next != null) change(next);
    }

    private void change(LivingEntity next) {
        applying = true;
        try {
            guard.setTarget(next);
        } finally {
            applying = false;
        }
        if (guard.getTarget() == next) {
            lastSeen = next;
            held = next;
            heldSince = guard.tickCount;
        } else {
            pauseUntil = guard.tickCount + PAUSE_TICKS;
        }
    }

    private boolean candidate(LivingEntity e) {
        return e != guard && e.isAlive() && e instanceof Enemy && !(e instanceof Player) && guard.canAttack(e) && valid(e);
    }

    private Cand cand(LivingEntity e, boolean ranged, double reach) {
        double dist = guard.distanceTo(e);
        boolean visible = guard.hasLineOfSight(e);
        int since = AttackerLog.sinceHit(guard, e);
        double range = ranged ? reach : reach + 2;
        boolean danger = visible && (since <= TargetRules.HIT_MEMORY || dist <= range);
        return new Cand(e.getId(), dist, visible, since, e.is(LOW_PRIORITY), danger);
    }

    boolean vetoes(LivingEntity next) {
        LivingEntity target = held;
        if (applying || target == null || next == target || !valid(target) || paused()) return false;
        boolean ranged = DutyState.holdsRanged(guard);
        double reach = DutyState.weaponReach(guard);
        Cand curCand = cand(target, ranged, reach);
        Cand nextCand = cand(next, ranged, reach);
        if (nextCand.lowPriority() && !curCand.lowPriority() && curCand.presentDanger()) return true;
        // Only the change HurtByTargetGoal makes on a hit; help calls, orders and the like pass.
        boolean hitChange = next == guard.getLastHurtByMob() && next instanceof Enemy && !(next instanceof Player)
                && guard.getLastHurtByMobTimestamp() != 0 && guard.tickCount - guard.getLastHurtByMobTimestamp() <= FRESH_HIT;
        if (!hitChange || !curCand.visible()) return false;
        if (!ranged && TargetRules.fightsHitterInReach(inReach(target), curCand.lowPriority(), inReach(next), nextCand)) return false;
        Cand best = TargetRules.best(List.of(curCand, nextCand));
        if (best == null || best.id() == curCand.id()) return true;
        int heldTicks = guard.tickCount - heldSince;
        boolean sw = ranged ? TargetRules.shouldSwitchRanged(heldTicks, curCand, best)
                : TargetRules.shouldSwitchMelee(heldTicks, curCand, best, reach);
        return !sw;
    }
}
