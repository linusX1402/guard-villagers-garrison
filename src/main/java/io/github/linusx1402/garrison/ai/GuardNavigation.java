package io.github.linusx1402.garrison.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.entity.Entity;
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
    /** A detour that has not arrived by now is abandoned and the destination resumed. */
    static final int DETOUR_LIMIT = 100;
    /** An enemy this close (squared) explains standing still: the guard is fighting, not stuck. */
    static final double FIGHT_DISTANCE_SQR = 3.5 * 3.5;

    private final Guard guard;
    private @Nullable BlockPos goal;
    private @Nullable Entity followed;
    private double goalSpeed = 1.0;
    private boolean internal;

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
        return super.moveTo(newPath, speedModifier);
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
        if (path == null || isDone() || !mob.onClimbable()) return;
        Vec3i next = path.getNextNodePos();
        if (next.getY() <= mob.getY()) return;
        mob.getJumpControl().jump();
        if (next.getX() == mob.getBlockX() && next.getZ() == mob.getBlockZ()) leanOnWall(next);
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
            if (isDone() || ++detourTicks > DETOUR_LIMIT) endDetour();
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
            return;
        }
    }

    private void endDetour() {
        detouring = false;
        resetWindow();
        internal = true;
        try {
            if (followed != null && followed.isAlive()) moveTo(followed, 1, goalSpeed);
            else if (goal != null) moveTo(createPath(goal, 0), goalSpeed);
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
