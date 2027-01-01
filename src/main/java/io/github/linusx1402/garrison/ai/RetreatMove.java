package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.Zone;
import net.minecraft.server.level.ServerLevel;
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

    /**
     * How far a fleeing guard may roam: {@code limit} blocks past its duty zone, or past {@code origin} (where the retreat began)
     * for a guard without a usable zone.
     */
    record Leash(@Nullable DutyZone zone, BlockPos origin, int limit) {
        /** Blocks past the limit at {@code pos}; negative inside. */
        double excess(BlockPos pos) {
            double d = zone != null ? zone.distance(pos) : Math.hypot(pos.getX() - origin.getX(), pos.getZ() - origin.getZ());
            return RetreatRules.leashExcess(d, limit);
        }

        /** Where the guard walks back to: the zone's centre (or its nearest claimed chunk), else the retreat's origin. */
        BlockPos home(BlockPos from) {
            if (zone == null) return origin;
            if (zone.anchor() != null && zone.claim() == null) return zone.anchor();
            return zone.nearestClaimColumn(from).orElse(zone.anchor() != null ? zone.anchor() : origin);
        }
    }

    /** Healthy guards of the guard's side and iron golems near it: the friends a fleeing guard prefers to run towards. */
    private static List<Vec3> friendsNear(Guard guard) {
        int returnAt = RetreatRules.effectiveReturn(GarrisonConfig.RETREAT_BELOW_PERCENT.get(), GarrisonConfig.RETREAT_RETURN_PERCENT.get());
        var box = guard.getBoundingBox().inflate(RetreatRules.FRIEND_REACH + 16);
        List<Vec3> friends = new ArrayList<>();
        for (Guard g : guard.level().getEntitiesOfClass(Guard.class, box, g -> g != guard && g.isAlive() && !g.isNoAi()
                && g.getRootVehicle() != guard.getRootVehicle()
                && RetreatRules.percent(g.getHealth(), g.getMaxHealth()) >= returnAt && CasterFocusGoal.sameSide(guard, g))) friends.add(g.position());
        for (var golem : guard.level().getEntitiesOfClass(net.minecraft.world.entity.animal.golem.IronGolem.class, box, g -> g.isAlive())) friends.add(golem.position());
        return friends;
    }

    /** The straight line from the guard to {@code pos} passes an enemy (the rule of {@link #pathBlocked}, on a few points of it). */
    private static boolean lineBlocked(Guard guard, BlockPos pos, List<LivingEntity> enemies) {
        if (enemies.isEmpty()) return false;
        List<RetreatRules.Point> line = new ArrayList<>();
        for (double f : new double[] {0.25, 0.5, 0.75, 1}) {
            line.add(new RetreatRules.Point(Mth.lerp(f, guard.getX(), pos.getX() + 0.5), pos.getY(), Mth.lerp(f, guard.getZ(), pos.getZ() + 0.5)));
        }
        List<RetreatRules.Point> foes = new ArrayList<>();
        for (LivingEntity e : enemies) foes.add(new RetreatRules.Point(e.getX(), e.getY(), e.getZ()));
        return RetreatRules.pathBlocked(line, foes, new RetreatRules.Point(guard.getX(), guard.getY(), guard.getZ()));
    }

    private static boolean dryOk(Guard guard, BlockPos pos) {
        var level = guard.level();
        if (Mounts.ridesOwnMount(guard) && MountedStroll.pick(level, List.of(pos), headroom(guard)) == null) return false; // the mount must fit with its rider
        return level.getFluidState(pos).isEmpty() && level.getFluidState(pos.below()).isEmpty()
                && !PortalAvoid.isPortal(level.getBlockState(pos)) && !PortalAvoid.isPortal(level.getBlockState(pos.below()));
    }

    /** Spots back towards {@code home} and straight sideways (for an enemy on the way home), at a safe distance from the threat: the way a guard at its limit circles. */
    private static List<BlockPos> circleSpots(Guard guard, LivingEntity threat, BlockPos home) {
        double dx = home.getX() + 0.5 - guard.getX();
        double dz = home.getZ() + 0.5 - guard.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        List<BlockPos> spots = new ArrayList<>();
        if (len < 1.0E-3) return spots;
        dx /= len;
        dz /= len;
        for (double degrees : new double[] {-90, -70, -35, 0, 35, 70, 90}) {
            double a = Math.toRadians(degrees);
            double rx = dx * Math.cos(a) - dz * Math.sin(a);
            double rz = dx * Math.sin(a) + dz * Math.cos(a);
            double reach = Math.min(14, len);
            BlockPos w = BlockPos.containing(guard.getX() + rx * reach, guard.getY(), guard.getZ() + rz * reach);
            BlockPos pos = guard.level().getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, w);
            if (Math.sqrt(threat.distanceToSqr(Vec3.atCenterOf(pos))) < RetreatRules.CIRCLE_SAFE || !dryOk(guard, pos)) continue;
            spots.add(pos);
        }
        return spots;
    }

    /** A path to a spot away from the threat on dry, safe ground (never water, lava or a portal), or null. Without a leash the
     *  spots farthest from the threat come first. With one, spots inside it come first, then the settlement's land and friends
     *  count (see {@link RetreatRules#awayScore}); near the limit, or when every way straight away leads past it, spots back towards the zone are sampled too; a spot past the limit
     *  is only tried as the last of the few paths. */
    static @Nullable Path pathAway(Guard guard, LivingEntity threat, Searches searches, @Nullable Leash leash) {
        List<BlockPos> spots = new ArrayList<>();
        for (int i = 0; i < AWAY_SPOTS; i++) {
            Vec3 spot = DefaultRandomPos.getPosAway(guard, 16, 7, threat.position());
            if (spot == null) continue;
            if (spot.distanceToSqr(guard.position()) < 16) continue; // a spot at its own feet is no way out
            BlockPos pos = BlockPos.containing(spot);
            if (!dryOk(guard, pos)) continue;
            spots.add(pos);
            if (leash != null && leash.excess(pos) > 0) { // half of a leg that ends outside: the guard looks again before it is far out
                BlockPos half = fitSpot(guard, BlockPos.containing(guard.position().lerp(spot, 0.5)));
                if (half != null && dryOk(guard, half)) spots.add(half);
            }
        }
        if (leash != null && (RetreatRules.nearLimit(leash.excess(guard.blockPosition())) || spots.stream().allMatch(p -> leash.excess(p) > 0))) spots.addAll(circleSpots(guard, threat, leash.home(guard.blockPosition())));
        List<BlockPos> tried;
        if (leash == null) {
            spots.sort(Comparator.comparingDouble((BlockPos p) -> threat.distanceToSqr(Vec3.atCenterOf(p))).reversed());
            tried = spots.subList(0, Math.min(AWAY_PATHS, spots.size()));
        } else {
            double now = Math.sqrt(threat.distanceToSqr(guard));
            spots.removeIf(p -> Math.sqrt(threat.distanceToSqr(Vec3.atCenterOf(p))) < now); // never towards the threat
            spots.removeIf(p -> lineBlocked(guard, p, searches.enemies())); // straight through the enemy: its path would be refused anyway
            List<Vec3> friends = friendsNear(guard);
            GarrisonData data = guard.level() instanceof ServerLevel sl ? GarrisonData.get(sl.getServer()) : null;
            Settlement home = data == null ? null
                    : Memberships.settlementOf(data, guard.getData(ModAttachments.GUARD_DUTY)).orElse(null);
            java.util.Map<BlockPos, Double> score = new java.util.HashMap<>();
            for (BlockPos p : spots) {
                double friend = -1;
                for (Vec3 f : friends) {
                    double d = Math.sqrt(f.distanceToSqr(Vec3.atCenterOf(p)));
                    if (friend < 0 || d < friend) friend = d;
                }
                boolean own = home != null && data.zoneAt(guard.level().dimension(), p, home.id()) == Zone.INSIDE;
                score.put(p, RetreatRules.awayScore(leash.excess(p), own, friend, Math.sqrt(threat.distanceToSqr(Vec3.atCenterOf(p)))));
            }
            spots.sort(Comparator.comparingDouble((BlockPos p) -> score.get(p)).reversed());
            tried = new ArrayList<>(spots.subList(0, Math.min(AWAY_PATHS, spots.size())));
            // A spot past the limit is the last of the few paths, and only when it is the best way left.
            BlockPos outside = spots.stream().filter(p -> leash.excess(p) > 0).findFirst().orElse(null);
            if (outside != null && tried.stream().noneMatch(p -> leash.excess(p) > 0)) {
                if (tried.size() >= AWAY_PATHS) tried.remove(tried.size() - 1);
                tried.add(outside);
            }
        }
        for (BlockPos pos : tried) {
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
