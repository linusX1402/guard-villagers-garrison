package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.KeepDistance;
import io.github.linusx1402.garrison.rules.KeepDistance.Point;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A mounted guard with a bow or crossbow keeps its distance from every enemy around it, not only from its target.
 *
 * <p>Why: the base mod's ranged goals only step back from a target within two blocks, so a horse stood among the enemies.
 * This goal has no flags and is added after the ranged goals: they keep aiming and shooting, and it overrides only their
 * movement. The path is searched once and handed to the navigation every tick, because the ranged goals stop it.
 */
public final class MountedKeepDistanceGoal extends Goal {
    private static final double SPEED = 1.0;
    private static final int CANDIDATES = 28;
    private static final int RIDE_RANGE = 16;
    private static final int SEARCH_INTERVAL = 10;
    /** A ride ends after this long; then the situation is judged afresh. */
    private static final int MAX_RIDE = 60;
    /** Blocks beyond the chase limit it may ride: a post's limit alone leaves no room between several enemies. */
    private static final double ZONE_ROOM = 8;
    /** Following a player, the guard does not ride further than this from them. */
    private static final double LEADER_RANGE = 24;

    private final Guard guard;
    private @Nullable Path path;
    private int nextSearch;
    private int rideEnd;

    public MountedKeepDistanceGoal(Guard guard) {
        this.guard = guard;
    }

    @Override
    public boolean canUse() {
        if (!active() || guard.tickCount < nextSearch) return false;
        nextSearch = guard.tickCount + SEARCH_INTERVAL;
        path = search();
        return path != null;
    }

    @Override
    public boolean canContinueToUse() {
        return active() && path != null && !path.isDone() && guard.tickCount < rideEnd;
    }

    @Override
    public void start() {
        rideEnd = guard.tickCount + MAX_RIDE;
        ride();
    }

    @Override
    public void tick() {
        // The enemies move too: look for a better way while riding.
        if (guard.tickCount >= nextSearch) {
            nextSearch = guard.tickCount + SEARCH_INTERVAL;
            Path better = search();
            if (better != null) path = better;
        }
        ride();
    }

    @Override
    public void stop() {
        path = null;
        guard.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    private void ride() {
        if (path != null && !path.isDone()) guard.getNavigation().moveTo(path, SPEED);
    }

    private boolean active() {
        LivingEntity target = guard.getTarget();
        return target != null && target.isAlive() && !RavagerEvadeGoal.isEvading(guard) && !guard.isPatrolling() && Mounts.ridesOwnMount(guard) && DutyState.holdsRanged(guard);
    }

    private @Nullable Path search() {
        LivingEntity target = guard.getTarget();
        if (target == null) return null;
        double shotRange = DutyState.weaponReach(guard) - 1;
        double wanted = Math.min(GarrisonConfig.MOUNTED_RANGED_DISTANCE.get(), shotRange);
        List<Point> enemies = new ArrayList<>();
        for (LivingEntity enemy : guard.level().getEntitiesOfClass(LivingEntity.class, guard.getBoundingBox().inflate(wanted + RIDE_RANGE, 8, wanted + RIDE_RANGE), this::isThreat)) {
            enemies.add(point(enemy.position()));
        }
        Point here = point(guard.position());
        if (!KeepDistance.tooClose(KeepDistance.nearest(here, enemies), wanted)) return null;

        DutyZone zone = DutyState.of(guard).activeZone(guard);
        LivingEntity leader = guard.isFollowing() ? guard.getOwner() : null;
        List<Vec3> spots = new ArrayList<>();
        for (int i = 0; i < CANDIDATES; i++) {
            Vec3 pos = LandRandomPos.getPos(guard, RIDE_RANGE, 7);
            if (pos == null) continue;
            if (zone != null && zone.distance(BlockPos.containing(pos)) > zone.chaseLimit() + ZONE_ROOM) continue;
            if (leader != null && leader.distanceToSqr(pos) > LEADER_RANGE * LEADER_RANGE) continue;
            spots.add(pos);
        }
        int best = KeepDistance.pick(here, spots.stream().map(MountedKeepDistanceGoal::point).toList(), enemies, point(target.position()), wanted, shotRange);
        return best < 0 ? null : guard.getNavigation().createPath(BlockPos.containing(spots.get(best)), 1);
    }

    private boolean isThreat(LivingEntity other) {
        if (other == guard || !other.isAlive()) return false;
        if (other == guard.getTarget()) return true;
        if (Allies.isAlly(guard, other)) return false;
        Entity victim = other instanceof Mob mob ? mob.getTarget() : null;
        return other instanceof Enemy || victim != null && (victim == guard || victim == guard.getVehicle());
    }

    private static Point point(Vec3 pos) {
        return new Point(pos.x, pos.z);
    }
}
