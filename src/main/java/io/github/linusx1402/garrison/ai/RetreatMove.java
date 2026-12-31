package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.RetreatRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/** Where a retreating guard goes, on foot or on its own horse: the path searches of {@link RetreatState}. */
final class RetreatMove {
    /** Free blocks the guard's mount needs (a camel is taller than a horse). */
    private static int headroom(Guard guard) {
        return guard.getVehicle() == null ? 3 : io.github.linusx1402.garrison.rules.MountKind.of(guard.getVehicle().getType()).map(io.github.linusx1402.garrison.rules.MountKind::headroom).orElse(3);
    }

    /** Speed modifier while running from a threat; {@link io.github.linusx1402.garrison.rules.GuardSpeed} still caps it. */
    static final double FLEE_SPEED = 1.0;
    /** Walking on to a refuge while safe. */
    static final double REST_SPEED = 0.6;
    /** Paths reach about 20 blocks (the guard's follow range); a longer way is walked in legs of this length, as in DutyGoal. */
    private static final double LEG_LENGTH = 14;
    private static final double DIRECT_DISTANCE = 16;
    /** A path that ends short still counts if its end is this much closer to the goal. */
    private static final double LEG_PROGRESS = 4;
    /** The next leg is planned while this many steps of the last one are left, so the guard does not stop in between. */
    private static final int LEG_ENDING = 6;
    private static final int AWAY_SPOTS = 10;
    private static final int AWAY_PATHS = 3;

    private RetreatMove() {}

    static double speed(RetreatRules.Phase phase) {
        return phase == RetreatRules.Phase.REST ? REST_SPEED : FLEE_SPEED;
    }

    /**
     * The path searches of one plan. The first is paid for by the guard's turn, each further one takes its own share of the
     * level's budget; once that is used up, {@link #denied} says that the plan is not finished, not that it failed.
     */
    static final class Searches {
        private final PathSchedule.Budget budget;
        private final long now;
        private boolean first = true;
        private boolean denied;
        private final List<LivingEntity> enemies;

        Searches(PathSchedule.Budget budget, long now, List<LivingEntity> enemies) {
            this.budget = budget;
            this.now = now;
            this.enemies = enemies;
        }

        List<LivingEntity> enemies() {
            return enemies;
        }

        /** True if {@code path} leads through enemies (see {@link RetreatRules#pathBlocked}). */
        boolean blocked(Guard guard, @Nullable Path path) {
            return path != null && pathBlocked(guard, path, enemies);
        }

        boolean next() {
            if (first) {
                first = false;
                return true;
            }
            if (!budget.tryAcquire(now, GarrisonConfig.MAX_PATH_SEARCHES_PER_TICK.get())) denied = true;
            return !denied;
        }

        boolean denied() {
            return denied;
        }
    }

    /** A path to within a block of {@code target}, or a good part of the way there; null when it leads nowhere. */
    static @Nullable Path towards(Guard guard, BlockPos target, Searches searches) {
        if (!searches.next()) return null;
        BlockPos here = guard.blockPosition();
        double left = Math.sqrt(here.distSqr(target));
        BlockPos step = target;
        if (left > DIRECT_DISTANCE) {
            double part = LEG_LENGTH / left;
            step = BlockPos.containing(Mth.lerp(part, here.getX(), target.getX()) + 0.5, Mth.lerp(part, here.getY(), target.getY()),
                    Mth.lerp(part, here.getZ(), target.getZ()) + 0.5);
        }
        Path path = guard.getNavigation().createPath(step, 1);
        if (path == null || path.getEndNode() == null || searches.blocked(guard, path)) return null;
        if (path.canReach() && step == target) return path;
        return Math.sqrt(path.getEndNode().asBlockPos().distSqr(target)) <= left - LEG_PROGRESS ? path : null;
    }

    /** The unfinished rest of {@code path} (from the node the guard walks to) against {@code enemies}. */
    static boolean pathBlocked(Guard guard, Path path, List<LivingEntity> enemies) {
        if (enemies.isEmpty()) return false;
        List<RetreatRules.Point> nodes = new ArrayList<>();
        for (int i = Math.min(path.getNextNodeIndex(), path.getNodeCount()); i < path.getNodeCount(); i++) {
            var n = path.getNode(i);
            nodes.add(new RetreatRules.Point(n.x + 0.5, n.y, n.z + 0.5));
        }
        List<RetreatRules.Point> foes = new ArrayList<>();
        for (LivingEntity e : enemies) foes.add(new RetreatRules.Point(e.getX(), e.getY(), e.getZ()));
        return RetreatRules.pathBlocked(nodes, foes, new RetreatRules.Point(guard.getX(), guard.getY(), guard.getZ()));
    }

    /**
     * Like {@link #towards}, and when the direct way leads through enemies a detour: a waypoint about 10 blocks to the left
     * or right of the direct line (the side with fewer enemies first), from where the rest is planned later.
     */
    static @Nullable Path towardsAround(Guard guard, BlockPos target, Searches searches) {
        Path direct = towards(guard, target, searches);
        if (direct != null || searches.denied() || searches.enemies().isEmpty()) return direct;
        Vec3 from = guard.position();
        double dx = target.getX() + 0.5 - from.x;
        double dz = target.getZ() + 0.5 - from.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-3) return null;
        double px = -dz / len * RetreatRules.DETOUR_SIDE;
        double pz = dx / len * RetreatRules.DETOUR_SIDE;
        double mx = from.x + dx * 0.5;
        double mz = from.z + dz * 0.5;
        List<BlockPos> sides = new ArrayList<>();
        for (int s : new int[] {1, -1}) {
            BlockPos w = BlockPos.containing(mx + px * s, from.y, mz + pz * s);
            sides.add(guard.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, w));
        }
        sides.sort(Comparator.comparingLong((BlockPos w) -> searches.enemies().stream()
                .filter(e -> e.distanceToSqr(Vec3.atCenterOf(w)) <= 64).count()));
        for (BlockPos w : sides) {
            Path path = towards(guard, w, searches);
            if (path != null) return path;
            if (searches.denied()) return null;
        }
        return null;
    }

    /** True when the guard has only a few steps of its path left. */
    static boolean pathEnding(Guard guard) {
        Path path = guard.getNavigation().getPath();
        return path != null && !path.isDone() && path.getEndNode() != null && path.getNodeCount() - path.getNextNodeIndex() <= LEG_ENDING;
    }

    /** True when the guard is about to finish a leg that ends short of {@code target}. */
    static boolean legEnding(Guard guard, BlockPos target) {
        Path path = guard.getNavigation().getPath();
        return pathEnding(guard) && !RetreatRules.arrived(Math.sqrt(path.getEndNode().asBlockPos().distSqr(target)));
    }

    /** A path to a spot away from the threat on dry, safe ground (never water, lava or a portal), or null. The random spots
     *  can lie sideways or close by, so the ones farthest from the threat are tried first. */
    static @Nullable Path pathAway(Guard guard, LivingEntity threat, Searches searches) {
        List<BlockPos> spots = new ArrayList<>();
        for (int i = 0; i < AWAY_SPOTS; i++) {
            Vec3 spot = DefaultRandomPos.getPosAway(guard, 16, 7, threat.position());
            if (spot == null) continue;
            if (spot.distanceToSqr(guard.position()) < 16) continue; // a spot at its own feet is no way out
            BlockPos pos = BlockPos.containing(spot);
            var level = guard.level();
            if (Mounts.ridesOwnMount(guard) && MountedStroll.pick(level, List.of(pos), headroom(guard)) == null) continue; // the mount must fit with its rider
            if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.below()).isEmpty()
                    || PortalAvoid.isPortal(level.getBlockState(pos)) || PortalAvoid.isPortal(level.getBlockState(pos.below()))) continue;
            spots.add(pos);
        }
        spots.sort(Comparator.comparingDouble((BlockPos p) -> threat.distanceToSqr(Vec3.atCenterOf(p))).reversed());
        for (BlockPos pos : spots.subList(0, Math.min(AWAY_PATHS, spots.size()))) {
            if (!searches.next()) return null;
            Path path = guard.getNavigation().createPath(pos, 0);
            if (searches.blocked(guard, path)) continue;
            // Farther than the search reaches (a horse's is shorter): the part it found is good if it leads away.
            if (path != null && path.getEndNode() != null && (path.canReach()
                    || Math.sqrt(threat.distanceToSqr(Vec3.atCenterOf(path.getEndNode().asBlockPos()))) >= guard.distanceTo(threat) + LEG_PROGRESS)) return path;
        }
        return null;
    }

    /**
     * The spot a following guard holds: 3 to 5 blocks behind its leader, seen from the threat (or from the guard when there is
     * none), on ground it can stand on. The nearest of a few distances and sideways steps wins; null when none is fit.
     */
    static @Nullable BlockPos behindSpot(Guard guard, LivingEntity leader, @Nullable LivingEntity threat) {
        Vec3 from = threat != null ? threat.position() : guard.position();
        double dx = leader.getX() - from.x;
        double dz = leader.getZ() - from.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1.0E-3) {
            dx = 1;
            dz = 0;
            len = 1;
        }
        dx /= len;
        dz /= len;
        var level = guard.level();
        boolean mounted = Mounts.ridesOwnMount(guard);
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (double distance : new double[] {4, 3, 5}) {
            for (double side : new double[] {0, 2, -2}) {
                double x = leader.getX() + dx * distance - dz * side;
                double z = leader.getZ() + dz * distance + dx * side;
                for (int dy : new int[] {0, -1, 1, -2, 2}) {
                    BlockPos pos = BlockPos.containing(x, leader.getY() + dy, z);
                    if (!standable(guard, pos) || mounted && MountedStroll.pick(level, List.of(pos), headroom(guard)) == null) continue;
                    double score = Math.abs(distance - 4) + Math.abs(side) + Math.abs(dy) * 0.5;
                    if (score < bestScore) {
                        bestScore = score;
                        best = pos;
                    }
                    break;
                }
            }
        }
        return best;
    }

    /** The nearest standable block to {@code pos} (same column, up to 2 up or down) where the guard, and its mount, fit; or null. */
    static @Nullable BlockPos fitSpot(Guard guard, BlockPos pos) {
        boolean mounted = Mounts.ridesOwnMount(guard);
        for (int dy : new int[] {0, -1, 1, -2, 2}) {
            BlockPos p = pos.offset(0, dy, 0);
            if (!standable(guard, p)) continue;
            if (mounted && MountedStroll.pick(guard.level(), List.of(p), headroom(guard)) == null) return null;
            return p;
        }
        return null;
    }

    private static boolean standable(Guard guard, BlockPos pos) {
        var level = guard.level();
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
                && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && level.getFluidState(pos).isEmpty() && !PortalAvoid.isPortal(level.getBlockState(pos))
                && !PortalAvoid.isPortal(level.getBlockState(pos.below()));
    }

    static boolean move(Guard guard, Path path, double speed) {
        return guard.getNavigation().moveTo(path, speed);
    }
}
