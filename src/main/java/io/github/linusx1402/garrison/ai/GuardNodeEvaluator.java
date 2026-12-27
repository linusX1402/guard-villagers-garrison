package io.github.linusx1402.garrison.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/**
 * Walking plus ladders. Why: vanilla ground paths have no vertical moves, so a guard only climbs a ladder by
 * accident and never plans a route up or down one. Here a climbable column links its nodes straight up and down;
 * {@link GuardNavigation} makes the guard climb when the next node is above it.
 */
public class GuardNodeEvaluator extends WalkNodeEvaluator {
    /** A ladder step costs a little more than a step on the ground, so stairs or a ramp win when they are as short. */
    private static final float CLIMB_MALUS = 1.0F;

    @Override
    public Node getStart() {
        // Mid-climb the guard is not on the ground; the base search would start at the foot of the ladder.
        BlockPos pos = mob.blockPosition();
        if (!mob.onGround() && climbable(pos.getX(), pos.getY(), pos.getZ())) return getStartNode(pos);
        return super.getStart();
    }

    @Override
    public int getNeighbors(Node[] neighbors, Node node) {
        int count = super.getNeighbors(neighbors, node);
        int x = node.x;
        int y = node.y;
        int z = node.z;
        // On or over a ladder the way down is the ladder: a drop beside it can be shorter, but the guard then lets go
        // of the ladder from wherever it hangs, not from the planned height, and takes the real fall.
        if (climbable(x, y, z) || climbable(x, y - 1, z)) count = withoutDrops(neighbors, count, y);
        // Up: the guard stands in the ladder and the ladder goes on. Stepping off at the top is a plain jump-on.
        if (climbable(x, y, z) && climbable(x, y + 1, z) && bodyFits(x, y + 1, z)) {
            count = add(neighbors, count, ladderNode(x, y + 1, z));
        }
        // Down: the ladder goes on below.
        if (climbable(x, y - 1, z) && bodyFits(x, y - 1, z)) {
            count = add(neighbors, count, ladderNode(x, y - 1, z));
        }
        // Onto a ladder from the side: into a ladder at the same height, or over the top of one that leads down.
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            int nx = x + direction.getStepX();
            int nz = z + direction.getStepZ();
            if ((climbable(nx, y, nz) || climbable(nx, y - 1, nz)) && bodyFits(nx, y, nz)) {
                count = add(neighbors, count, ladderNode(nx, y, nz));
            }
        }
        if (PortalAvoid.applies(mob)) {
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            count = PortalAvoid.filter(neighbors, count, node,
                    (cx, cy, cz) -> PortalAvoid.isPortal(currentContext.getBlockState(pos.set(cx, cy, cz))), entityHeight, entityWidth);
        }
        return count;
    }

    private int withoutDrops(Node[] neighbors, int count, int y) {
        int kept = 0;
        for (int i = 0; i < count; i++) {
            if (neighbors[i].y < y) continue;
            neighbors[kept++] = neighbors[i];
        }
        return kept;
    }

    private Node ladderNode(int x, int y, int z) {
        Node node = getNode(x, y, z);
        if (node.type == PathType.BLOCKED || node.costMalus < 0.0F) {
            node.type = PathType.WALKABLE;
            node.costMalus = CLIMB_MALUS;
        } else {
            node.costMalus = Math.max(node.costMalus, CLIMB_MALUS);
        }
        return node;
    }

    private static int add(Node[] neighbors, int count, Node node) {
        if (node.closed || count >= neighbors.length) return count;
        for (int i = 0; i < count; i++) {
            if (neighbors[i] == node) return count;
        }
        neighbors[count] = node;
        return count + 1;
    }

    private boolean climbable(int x, int y, int z) {
        return currentContext.getBlockState(new BlockPos(x, y, z)).is(BlockTags.CLIMBABLE);
    }

    /** Every block the guard's body would fill is a ladder or has no collision, and none of them hurts. */
    private boolean bodyFits(int x, int y, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy < entityHeight; dy++) {
            pos.set(x, y + dy, z);
            BlockState state = currentContext.getBlockState(pos);
            if (isBurningBlock(state) || state.getFluidState().is(FluidTags.LAVA)) return false;
            if (!state.is(BlockTags.CLIMBABLE) && !state.getCollisionShape(currentContext.level(), pos).isEmpty()) return false;
        }
        return true;
    }
}
