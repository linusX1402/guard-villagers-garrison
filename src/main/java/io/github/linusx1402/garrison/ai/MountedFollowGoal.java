package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.LevelRideGrid;
import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.rules.MountedFollowRules;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.configuration.GuardConfig;

/**
 * The follow of a guard that rides its own mount: the base mod's follow goal and teleport are switched off for it (see
 * the Garrison mixins), because both would move only the rider. Starts at the configured start distance, stops at the
 * stop distance, catches up faster beyond the catch-up distance and teleports horse and rider together beyond the
 * teleport distance. The navigation is fetched per call: it is the horse's.
 */
public final class MountedFollowGoal extends Goal {
    private static final int TELEPORT_RETRY_TICKS = 20;
    private static final int MIN_RING = 3;
    /** Blocks before a dead end from which the horse goes slowly. */
    private static final double DEAD_END_SLOW_ZONE = 8.0;
    private static final int MAX_RING = 5;

    private final Guard guard;
    private int recalcPath;
    private double speed = MountedFollowRules.FOLLOW_SPEED;
    private long nextTeleportTry;

    public MountedFollowGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** The speed modifier of the last path request (for tests). */
    public double speed() {
        return speed;
    }

    private @Nullable LivingEntity leader() {
        if (!guard.isFollowing() || !Mounts.ridesOwnMount(guard)) return null;
        // A tied or led horse is not pulled on its lead: no follow and no teleport.
        if (guard.getVehicle() instanceof AbstractHorse horse && horse.isLeashed()) return null;
        LivingEntity leader = guard.getOwner();
        return leader != null && leader.isAlive() && leader.level() == guard.level() ? leader : null;
    }

    @Override
    public boolean canUse() {
        LivingEntity leader = leader();
        return leader != null && MountedFollowRules.step(false, guard.distanceTo(leader),
                startDistance(), stopDistance())
                == MountedFollowRules.Step.START;
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity leader = leader();
        return leader != null && MountedFollowRules.step(true, guard.distanceTo(leader),
                startDistance(), stopDistance())
                == MountedFollowRules.Step.FOLLOWING;
    }

    @Override
    public void start() {
        recalcPath = 0;
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity leader = leader();
        if (leader == null) return;
        double distance = guard.distanceTo(leader);
        long now = guard.level().getGameTime();
        if (now >= nextTeleportTry && GuardConfig.COMMON.guardTeleport.get()
                && MountedFollowRules.wantsTeleport(distance, MountedFollowRules.teleportDistance(startDistance(),
                        GarrisonConfig.MOUNTED_FOLLOW_TELEPORT_DISTANCE.get()), true,
                flying(leader), guard.getTarget() != null)) {
            nextTeleportTry = now + TELEPORT_RETRY_TICKS;
            if (teleportNear(leader)) return;
        }
        guard.getLookControl().setLookAt(leader, 10.0F, guard.getMaxHeadXRot());
        if (--recalcPath <= 0) {
            recalcPath = adjustedTickDelay(10);
            speed = MountedFollowRules.speed(distance, GarrisonConfig.MOUNTED_CATCH_UP_DISTANCE.get(), stopDistance());
            // The search counts the rider's height (NodeEvaluatorMixin). No path (the horse is in the air, say) keeps the current one.
            Path path = guard.getNavigation().createPath(leader, 0);
            if (path == null) return;
            // Close to the end of a path that does not lead to the leader (a low ceiling, a cliff): slow, a fast horse coasts on.
            if (!path.canReach() && path.getEndNode() != null
                    && path.getEndNode().asBlockPos().closerToCenterThan(guard.position(), DEAD_END_SLOW_ZONE)) speed = MountedFollowRules.SLOW_SPEED;
            // A camel catches up at its charge pace, otherwise it travels at its full pace.
            guard.getNavigation().moveTo(path, speed >= MountedFollowRules.CATCH_UP_SPEED ? Camels.chargeModifier(guard).orElse(speed) : speed);
        }
    }

    private static double startDistance() {
        return GarrisonConfig.MOUNTED_FOLLOW_START_DISTANCE.get();
    }

    private static double stopDistance() {
        return MountedFollowRules.stopDistance(startDistance(), GarrisonConfig.MOUNTED_FOLLOW_STOP_DISTANCE.get());
    }

    private static boolean flying(LivingEntity leader) {
        return leader.isFallFlying() || (leader instanceof Player player && player.getAbilities().flying);
    }

    /** Moves the horse (the rider goes with it) next to the leader. False when there is no clear spot: nothing moves. */
    private boolean teleportNear(LivingEntity leader) {
        if (!(guard.level() instanceof ServerLevel level) || !(guard.getVehicle() instanceof Entity horse)) return false;
        Entity root = guard.getRootVehicle();
        BlockPos spot = findSpot(level, root, leader.blockPosition(), guard.getRandom().nextInt(1 << 16));
        if (spot == null) return false;
        guard.getNavigation().stop();
        root.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        root.fallDistance = 0.0;
        horse.setDeltaMovement(0, 0, 0);
        return true;
    }

    /**
     * Every cell the box covers must be fit to stand in: the feet layer WALKABLE by the walk node evaluator (no fire, powder
     * snow, berries, cobweb or damaging neighbours), the layers above open or walkable; the floor is no leaves or magma.
     */
    private static boolean safe(ServerLevel level, Entity horse, AABB box, int feetY, int headroom) {
        if (!(horse instanceof net.minecraft.world.entity.Mob mob)) return false;
        PathfindingContext context = new PathfindingContext(level, mob);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX); x++) {
            for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ); z++) {
                BlockState floor = level.getBlockState(pos.set(x, feetY - 1, z));
                if (floor.is(BlockTags.LEAVES) || floor.is(Blocks.MAGMA_BLOCK)) return false;
                // Water next to the box is fine, the box itself is checked for liquids.
                PathType feet = WalkNodeEvaluator.getPathTypeStatic(context, pos.set(x, feetY, z));
                if (feet != PathType.WALKABLE && feet != PathType.WATER_BORDER) return false;
                for (int y = feetY + 1; y < feetY + headroom; y++) {
                    PathType type = WalkNodeEvaluator.getPathTypeStatic(context, pos.set(x, y, z));
                    if (type != PathType.OPEN && type != PathType.WALKABLE && type != PathType.WATER_BORDER) return false;
                }
            }
        }
        return true;
    }

    /** A feet position around {@code around} where the mount with its rider fits (its own width and headroom), or null. Loaded chunks only. */
    public static @Nullable BlockPos findSpot(ServerLevel level, Entity horse, BlockPos around, int start) {
        LevelRideGrid grid = new LevelRideGrid(level);
        List<int[]> offsets = MountedFollowRules.ringOffsets(MIN_RING, MAX_RING);
        double halfWidth = horse.getBbWidth() / 2.0;
        int headroom = MountKind.of(horse.getType()).map(MountKind::headroom).orElse(Rideable.HEADROOM);
        for (int i = 0; i < offsets.size(); i++) {
            int[] o = offsets.get((i + start) % offsets.size());
            int x = around.getX() + o[0];
            int z = around.getZ() + o[1];
            if (!level.hasChunkAt(new BlockPos(x, around.getY(), z))) continue;
            for (int y = around.getY() + 2; y >= around.getY() - 3; y--) {
                if (Rideable.check(grid, x, y, z, headroom).isPresent()) continue;
                AABB box = new AABB(x + 0.5 - halfWidth, y, z + 0.5 - halfWidth, x + 0.5 + halfWidth, y + headroom, z + 0.5 + halfWidth);
                if (level.noCollision(horse, box) && !level.containsAnyLiquid(box) && safe(level, horse, box, y, headroom)) return new BlockPos(x, y, z);
            }
        }
        return null;
    }
}
