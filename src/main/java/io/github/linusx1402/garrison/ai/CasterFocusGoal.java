package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CasterFocusRules;
import io.github.linusx1402.garrison.rules.CasterFocusRules.Assign;
import io.github.linusx1402.garrison.rules.CasterFocusRules.CasterC;
import io.github.linusx1402.garrison.rules.CasterFocusRules.GuardC;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * On the target selector, flagless, every tick while the guard fights or holds a claim. Every 20 ticks (staggered) it works out
 * which guards of its group go for which caster and keeps its own claim; every tick it puts the claimed caster back as the target,
 * because {@code TargetGoal.stop()} nulls the target after any HurtByTargetGoal takeover. It never nulls a target itself.
 */
final class CasterFocusGoal extends Goal {
    private static final int SCAN = 20;
    private static final int SIGHT_CHECK = 5;
    private static final double SCAN_RANGE = CasterFocusRules.GROUP_RADIUS + 8;
    /** Melee guards that were hit this recently take no new claim. */
    private static final int HIT_RECENTLY = 60;

    private final Guard guard;

    CasterFocusGoal(Guard guard) {
        this.guard = guard;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canUse() {
        return CasterFocus.enabled() && guard.isAlive() && !guard.isNoAi() && (guard.getTarget() != null || CasterFocus.claim(guard) != null);
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void stop() {
        // Never the target: a stop must not undo a focus. The claim ends in tick() or by its TTL.
        if (!CasterFocus.enabled() || !guard.isAlive()) CasterFocus.drop(guard.getUUID(), 0, 0);
    }

    @Override
    public void tick() {
        if (!(guard.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        CasterFocus.Claim claim = CasterFocus.claim(guard);
        if (claim != null && !keep(level, claim, now)) claim = CasterFocus.claim(guard);
        if (claim != null && claim.pausedUntil <= now && (guard.getId() + guard.tickCount) % SIGHT_CHECK == 0) claim = checkSight(level, claim, now);
        if ((guard.getId() + guard.tickCount) % SCAN == 0 && guard.getTarget() != null) claim = scan(level, now);
        if (claim == null || claim.pausedUntil > now) return;
        LivingEntity caster = casterOf(level, claim);
        if (caster == null) return;
        if (CasterFocus.closeHitter(guard, claim.caster) != null) {
            claim.pausedUntil = now + CasterFocusRules.PAUSE;
            return;
        }
        if (guard.getTarget() == caster) return;
        guard.setTarget(caster);
        // Refused by the leash, the retreat, the duty zone or another goal: free the claim, don't retry every tick.
        if (guard.getTarget() != caster) CasterFocus.drop(guard.getUUID(), now, CasterFocusRules.RECLAIM_COOLDOWN);
    }

    /** Frees the claim and returns false when it can no longer hold. */
    private boolean keep(ServerLevel level, CasterFocus.Claim claim, long now) {
        LivingEntity caster = casterOf(level, claim);
        if (caster == null || now > claim.expires || RetreatState.isRetreating(guard) || guard.isNoAi()) {
            CasterFocus.drop(guard.getUUID(), now, CasterFocusRules.RECLAIM_COOLDOWN);
            return false;
        }
        return true;
    }

    private CasterFocus.@Nullable Claim checkSight(ServerLevel level, CasterFocus.Claim claim, long now) {
        LivingEntity caster = casterOf(level, claim);
        if (caster != null && guard.hasLineOfSight(caster)) {
            claim.lastSeen = now;
            return claim;
        }
        if (now - claim.lastSeen > CasterFocusRules.LOST_SIGHT) {
            CasterFocus.drop(guard.getUUID(), now, CasterFocusRules.RECLAIM_COOLDOWN);
            return null;
        }
        return claim;
    }

    private @Nullable LivingEntity casterOf(ServerLevel level, CasterFocus.Claim claim) {
        return level.getEntity(claim.caster) instanceof LivingEntity e && e.isAlive() ? e : null;
    }

    /** The guards of the same side that fight near this guard (the notion of {@link Helping}: same settlement or leader). */
    private List<Guard> group(ServerLevel level) {
        return level.getEntitiesOfClass(Guard.class, guard.getBoundingBox().inflate(CasterFocusRules.GROUP_RADIUS),
                g -> g.isAlive() && !g.isNoAi() && g.distanceTo(guard) <= CasterFocusRules.GROUP_RADIUS && !RetreatState.isRetreating(g)
                        && (g == guard || g.getTarget() != null || CasterFocus.claim(g) != null) && sameSide(guard, g));
    }

    /** Guards help each other within a settlement or under one leader; guards of neither kind stand together. */
    static boolean sameSide(Guard a, Guard b) {
        var da = a.getData(ModAttachments.GUARD_DUTY);
        var db = b.getData(ModAttachments.GUARD_DUTY);
        var sa = da.membership().settlement();
        var sb = db.membership().settlement();
        if (sa.isPresent() || sb.isPresent()) return sa.equals(sb);
        return da.leader().equals(db.leader());
    }

    private CasterFocus.@Nullable Claim scan(ServerLevel level, long now) {
        CasterFocus.Claim mine = CasterFocus.claim(guard);
        List<LivingEntity> casters = level.getEntitiesOfClass(LivingEntity.class, guard.getBoundingBox().inflate(SCAN_RANGE),
                e -> e.isAlive() && e instanceof Enemy && e.is(CasterFocus.PRIORITY) && guard.canAttack(e));
        if (casters.isEmpty()) {
            if (mine != null) CasterFocus.drop(guard.getUUID(), now, 0);
            return null;
        }
        List<Guard> group = group(level);
        Map<UUID, LivingEntity> byUuid = new HashMap<>();
        for (LivingEntity c : casters) byUuid.put(c.getUUID(), c);
        List<CasterC> casterCs = new ArrayList<>();
        for (LivingEntity c : casters) {
            double nearest = Double.MAX_VALUE;
            for (Guard g : group) nearest = Math.min(nearest, g.distanceTo(c));
            casterCs.add(new CasterC(c.getId(), -nearest));
        }
        List<GuardC> guardCs = new ArrayList<>();
        for (Guard g : group) {
            CasterFocus.Claim gc = CasterFocus.claim(g);
            boolean cooling = gc == null && CasterFocus.coolingDown(g, now);
            boolean ranged = DutyState.holdsRanged(g);
            Map<Integer, Double> dist = new HashMap<>();
            Integer claimed = null;
            if (!cooling) {
                for (LivingEntity c : casters) {
                    boolean holding = gc != null && gc.caster.equals(c.getUUID());
                    boolean visible = g.hasLineOfSight(c) || holding && now - gc.lastSeen <= CasterFocusRules.LOST_SIGHT;
                    double d = g.distanceTo(c);
                    boolean hitRecently = !holding && g.getLastHurtByMob() != null && g.tickCount - g.getLastHurtByMobTimestamp() <= HIT_RECENTLY;
                    if (CasterFocusRules.mayClaim(ranged, d, DutyState.weaponReach(g), visible, inZone(g, c), hitRecently, group.size())) {
                        dist.put(c.getId(), d);
                        if (holding) claimed = c.getId();
                    }
                }
            }
            guardCs.add(new GuardC(g.getId(), ranged, !dist.isEmpty(), dist, claimed));
        }
        for (Assign a : CasterFocusRules.assign(casterCs, guardCs)) {
            if (a.guardId() != guard.getId()) continue;
            if (!(level.getEntity(a.casterId()) instanceof LivingEntity caster)) break;
            if (mine != null && mine.caster.equals(caster.getUUID())) {
                mine.expires = now + CasterFocusRules.CLAIM_TTL;
                return mine;
            }
            return CasterFocus.claim(guard, caster.getUUID(), now);
        }
        // Not picked (any more): another guard takes over, or the group is too small.
        if (mine != null) CasterFocus.drop(guard.getUUID(), now, 0);
        return null;
    }

    private static boolean inZone(Guard g, LivingEntity caster) {
        DutyState state = DutyState.of(g);
        DutyZone zone = state.activeZone(g);
        return zone == null || state.mayTarget(g, zone, caster);
    }
}
