package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.GuardSpeed;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The base mod's guard navigation with ladder routes, a larger search budget and recovery from standing still.
 * Installed by {@code GuardMixin}.
 *
 * <p>Why the climbing push: a mob rises on a ladder only while it presses against a wall or jumps. A guard whose
 * next node is straight above it touches no wall, so it jumps until it reaches that node; going down it just slides.
 *
 * <p>Why the recovery: guards wedge against fences, doors and each other while a path is still in progress, and
 * vanilla waits 100 ticks before it drops the path. First a hop with a fresh path; if that does not free the guard,
 * a short walk to a random spot nearby, then the original destination again.
 */
public class GuardNavigation extends Guard.GuardGroundPathNavigation {
    /** Twice the vanilla node budget: villages are mazes of fences, doors and stairs, and ladders add a dimension. */
    static final float SEARCH_MULTIPLIER = 2.0F;
    /** Ticks a guard may hold still on a path before it counts as stuck. */
    static final int STUCK_WINDOW = 40;
    /** Less movement than this (squared: 0.5 blocks) within the window means stuck. */
    static final double STUCK_DISTANCE_SQR = 0.5 * 0.5;
    /** The detour spot lies 3 to 6 blocks away. */
    static final int DETOUR_MIN = 3;
    static final int DETOUR_MAX = 6;
    /** Extra path length for the way back: a detour away from the destination would otherwise put it out of range and the guard stopped short. */
    static final int DETOUR_SLACK = 2 * DETOUR_MAX;
    /** A detour that has not arrived by now is abandoned and the destination resumed. */
    static final int DETOUR_LIMIT = 100;
    /** An enemy this close (squared) explains standing still: the guard is fighting, not stuck. */
    static final double FIGHT_DISTANCE_SQR = 3.5 * 3.5;

    /** Blocks per tick a guard is nudged towards the centre of a ladder column while it climbs down. */
    static final double CENTRE_STEP = 0.06;
    /** Blocks per tick a guard is nudged off the ladder sideways, at the foot or on a landing. */
    static final double STEP_OFF_STEP = 0.1;

    /** A follower farther than this (squared) from its leader hurries. */
    static final double CATCH_UP_DISTANCE_SQR = 10 * 10;

    private final Guard guard;
    private @Nullable BlockPos goal;
    private @Nullable Entity followed;
    private double goalSpeed = 1.0;
    private boolean internal;
    private boolean blockingAtMove;

    private Vec3 windowPos = Vec3.ZERO;
    private int windowTicks;
    private boolean hopped;
    private boolean detouring;
    private int hops;
    private int detours;
    private int detourTicks;

    public GuardNavigation(Guard guard, Level level) {
        super(guard, level);
        this.guard = guard;
        setMaxVisitedNodesMultiplier(SEARCH_MULTIPLIER);
    }

    /** Goals that raise the budget for one search reset it afterwards; back to the guard's budget, not vanilla's. */
    @Override
    public void resetMaxVisitedNodesMultiplier() {
        setMaxVisitedNodesMultiplier(SEARCH_MULTIPLIER);
    }

    @Override
    protected PathFinder createPathFinder(int maxVisitedNodes) {
        nodeEvaluator = new GuardNodeEvaluator();
        return new PathFinder(nodeEvaluator, maxVisitedNodes);
    }

    @Override
    public boolean moveTo(@Nullable Path newPath, double speedModifier) {
        // Every goal's move ends here. A detour holds its own course; the goals' latest wish is only remembered.
        if (!internal && newPath != null) {
            goal = newPath.getTarget();
            followed = null;
            goalSpeed = speedModifier;
            if (detouring) return true;
        }
        blockingAtMove = shieldUp();
        return super.moveTo(newPath, limited(speedModifier));
    }

    /** From the first tick the shield is in use: the base mod slows the guard at once, isBlocking() follows five ticks later. */
    private boolean shieldUp() {
        return guard.isUsingItem() && guard.getUseItem().has(DataComponents.BLOCKS_ATTACKS);
    }

    /** The goal's speed modifier within {@link GuardSpeed}'s limit; potions and the shield penalty still count on top. */
    private double limited(double speedModifier) {
        return GuardSpeed.limit(speedModifier, guard.getAttributeBaseValue(Attributes.MOVEMENT_SPEED), GarrisonConfig.GUARD_TOP_SPEED.get(), catchingUp(), shieldUp());
    }

    private boolean catchingUp() {
        if (!guard.isFollowing() || guard.getTarget() != null) return false;
        LivingEntity leader = guard.getOwner();
        return leader != null && guard.distanceToSqr(leader) > CATCH_UP_DISTANCE_SQR;
    }

    @Override
    public boolean moveTo(Entity target, int reachRange, double speedModifier) {
        boolean moving = super.moveTo(target, reachRange, speedModifier);
        if (moving && !internal) followed = target;
        return moving;
    }

    @Override
    public void stop() {
        if (!internal) {
            detouring = false;
            resetWindow();
        }
        super.stop();
    }

    @Override
    public void tick() {
        // The speed cap depends on the shield; when it changes during a path, apply the cap anew to the goal's wish.
        if (shieldUp() != blockingAtMove) {
            blockingAtMove = shieldUp();
            if (!isDone()) speedModifier = limited(goalSpeed);
        }
        recoverFromStanding();
        // Off the ground the base navigation only passes a node it is above, so a guard over the top of a ladder
        // kept aiming at that node and climbed back up to it. In a ladder column, a node is reached once the guard is
        // level with it: not earlier, or it steps off the ladder above the node and the drop exceeds a safe fall.
        if (path != null && !isDone() && !mob.onGround()) {
            Vec3i next = path.getNextNodePos();
            if (next.getX() == mob.getBlockX() && next.getZ() == mob.getBlockZ()
                    && mob.getY() <= next.getY() + 0.05 && mob.getY() > next.getY() - 1
                    && path.getNextNodeIndex() + 1 < path.getNodeCount()) {
                path.advance();
            }
        }
        int before = path == null ? 0 : path.getNextNodeIndex();
        super.tick();
        holdLadderNode(before);
        if (path == null || isDone()) return;
        Vec3i next = path.getNextNodePos();
        if (goesDownLadder(next)) {
            slideDown(next);
            return;
        }
        if (!mob.onClimbable()) return;
        if (leavesLadderSideways(next)) {
            nudgeTowards(next, STEP_OFF_STEP);
            return;
        }
        if (next.getY() <= mob.getY()) return;
        mob.getJumpControl().jump();
        if (next.getX() == mob.getBlockX() && next.getZ() == mob.getBlockZ()) leanOnWall(next);
    }

    /** The guard is in the column of a ladder that the path follows down from here (or about to drop into it). */
    private boolean goesDownLadder(Vec3i next) {
        if (next.getX() != mob.getBlockX() || next.getZ() != mob.getBlockZ()) return false;
        if (!mob.level().getBlockState(new BlockPos(next.getX(), next.getY(), next.getZ())).is(BlockTags.CLIMBABLE)) return false;
        if (next.getY() + 0.05 < mob.getY()) return true;
        int index = path.getNextNodeIndex() + 1;
        if (!mob.onClimbable() || index >= path.getNodeCount() || mob.getY() > next.getY() + 0.05) return false;
        Node after = path.getNode(index);
        return after.x == next.getX() && after.z == next.getZ() && after.y < next.getY();
    }

    /**
     * Why: the move control steers a guard on a ladder towards the centre of the node and, with the ladder's own
     * collision box around it, jumps ("step up") on every tick it is off centre. On a ladder a jump is a climb, and
     * any brush against the rim of a hole in a floor climbs too: in a loft hole the guard hovered between the top
     * rungs and the floor for good. Going down a ladder column it is told to stand still and is nudged to the centre
     * by hand; the ladder lets it slide down.
     */
    private void slideDown(Vec3i next) {
        nudgeTowards(next, CENTRE_STEP);
    }

    /** On a ladder, with the next node beside it at the same height or lower: the guard walks off the ladder. */
    private boolean leavesLadderSideways(Vec3i next) {
        int dx = next.getX() - mob.getBlockX();
        int dz = next.getZ() - mob.getBlockZ();
        return (dx != 0 || dz != 0) && Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && next.getY() <= mob.getY() + 0.05
                && mob.level().getBlockState(new BlockPos(mob.getBlockX(), mob.getBlockY(), mob.getBlockZ())).is(BlockTags.CLIMBABLE);
    }

    /** Stands the move control down and moves the guard by hand: the move control would jump, which climbs on a ladder. */
    private void nudgeTowards(Vec3i node, double step) {
        mob.getMoveControl().setWantedPosition(mob.getX(), mob.getY(), mob.getZ(), speedModifier);
        double dx = node.getX() + 0.5 - mob.getX();
        double dz = node.getZ() + 0.5 - mob.getZ();
        double scale = Math.min(1.0, step / Math.max(1.0E-6, Math.hypot(dx, dz)));
        mob.setDeltaMovement(dx * scale, mob.getDeltaMovement().y, dz * scale);
    }

    /**
     * Why: with the next node straight above, the move control still walks forward at full speed, in whatever
     * direction the few centimetres to the column centre point. The guard wandered off the side of the ladder and
     * fell. Aimed into the wall behind the ladder instead, it stays in the column and climbs against the wall.
     */
    private void leanOnWall(Vec3i next) {
        BlockPos column = mob.blockPosition();
        BlockState climbable = mob.level().getBlockState(column);
        Direction wall = null;
        if (climbable.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            wall = climbable.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        } else {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos beside = column.relative(side);
                if (!mob.level().getBlockState(beside).getCollisionShape(mob.level(), beside).isEmpty()) {
                    wall = side;
                    break;
                }
            }
        }
        if (wall == null) return;
        mob.getMoveControl().setWantedPosition(next.getX() + 0.5 + wall.getStepX(), next.getY(),
                next.getZ() + 0.5 + wall.getStepZ(), speedModifier);
    }

    /**
     * Vanilla passes a node once the guard is within a block of it in height. On the way down that is a block too
     * early: the guard would head for the next node, usually beside the ladder, and let go high above it. Only on the
     * way down: at the top of a ladder the guard rises past the last ladder node and must head on for the tower.
     */
    private void holdLadderNode(int index) {
        if (path == null || path.getNextNodeIndex() <= index || index >= path.getNodeCount()) return;
        Node passed = path.getNode(index);
        if (!path.isDone() && path.getNextNodePos().getY() >= passed.y) return;
        boolean ladder = mob.level().getBlockState(new BlockPos(passed.x, passed.y, passed.z)).is(BlockTags.CLIMBABLE)
                || mob.level().getBlockState(new BlockPos(passed.x, passed.y - 1, passed.z)).is(BlockTags.CLIMBABLE);
        if (ladder && mob.getY() > passed.y + 0.05 && mob.getBlockX() == passed.x && mob.getBlockZ() == passed.z) {
            path.setNextNodeIndex(index);
        }
    }

    /** Only a guard that is on the ground, on a path in progress and not in a fight can be stuck; anything else resets. */
    private void recoverFromStanding() {
        if (detouring) {
            if (isDone() || mob.getTarget() != null || ++detourTicks > DETOUR_LIMIT) endDetour();
            return;
        }
        if (isDone() || !mob.onGround() || fighting()) {
            resetWindow();
            return;
        }
        if (++windowTicks < STUCK_WINDOW) return;
        boolean stuck = mob.position().distanceToSqr(windowPos) < STUCK_DISTANCE_SQR;
        resetWindow();
        if (!stuck) {
            hopped = false;
        } else if (!hopped) {
            hopped = true;
            hops++;
            mob.getJumpControl().jump();
            recomputePath();
        } else {
            hopped = false;
            startDetour();
        }
    }

    private boolean fighting() {
        var target = mob.getTarget();
        return target != null && mob.distanceToSqr(target) < FIGHT_DISTANCE_SQR;
    }

    private void resetWindow() {
        windowPos = mob.position();
        windowTicks = 0;
        if (isDone()) hopped = false;
    }

    private void startDetour() {
        for (int attempt = 0; attempt < 8; attempt++) {
            Vec3 spot = DefaultRandomPos.getPos(guard, DETOUR_MAX, 3);
            if (spot == null || mob.position().distanceToSqr(spot) < DETOUR_MIN * DETOUR_MIN) continue;
            internal = true;
            try {
                Path side = createPath(BlockPos.containing(spot), 0);
                if (side != null && moveTo(side, speedModifier)) {
                    detouring = true;
                    detours++;
                    detourTicks = 0;
                }
            } finally {
                internal = false;
            }
            if (detouring) return;
        }
    }

    private void endDetour() {
        detouring = false;
        resetWindow();
        internal = true;
        try {
            if (followed != null && followed.isAlive()) moveTo(followed, 1, goalSpeed);
            else if (goal != null) moveTo(createPath(goal, 0, (int) guard.getAttributeValue(Attributes.FOLLOW_RANGE) + DETOUR_SLACK), goalSpeed);
        } finally {
            internal = false;
        }
    }

    /** Hops made to free a stuck guard; read by tests. */
    public int hops() {
        return hops;
    }

    /** Detours started to free a stuck guard; read by tests. */
    public int detours() {
        return detours;
    }
}
