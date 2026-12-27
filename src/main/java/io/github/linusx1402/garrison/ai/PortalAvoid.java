package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Keeps guards (also on a horse) out of nether portals when they move on their own. Why at path level: a stroll,
 * a patrol and a fight all end in a path search, so one filter on the neighbours of a search covers every goal, base mod
 * included. Following a player is exempt; being pushed or led is not a path and is not covered.
 * <p>
 * Touching any part of a portal block sends a non-player through at once, so what counts is the whole body, not the
 * node's own column: a mob at node (x, y, z) covers the cells x..x+w-1 and z..z+w-1, with w the search's entity width
 * (1 for a guard, 2 for a horse). A node whose footprint holds a portal is rejected, and one with a portal in the cells
 * that touch the footprint's four sides costs more. The ring of extra cost is what keeps path smoothing and corner
 * cutting honest: two planned nodes around a corner can be joined by a diagonal line that passes the corner of the fourth
 * cell (a diagonal move past a portal is refused). Beside a portal stays reachable, so a post or a one-wide corridor
 * works; a mob that is in a portal can always walk out.
 * <p>
 * Steps without a path (backing off in a fight, {@code MoveControl} strafing) are checked on the body's box instead,
 * see {@link #stepsIntoPortal(Cells, double, double, double, double, double, double, double, double, double)}.
 */
public final class PortalAvoid {
    /** At most this many blocks of the body are looked at per column. */
    private static final int MAX_HEIGHT = 4;
    /** Extra path cost of a node beside a portal. */
    public static final float NEAR_MALUS = 8.0F;
    /** How far ahead a mob looks when it steps without a path. */
    public static final double STEP_LOOKAHEAD = 0.35;
    private static final double EDGE = 1.0E-7;

    private PortalAvoid() {}

    /** Reads whether a block cell is a portal. */
    @FunctionalInterface
    public interface Cells {
        boolean portal(int x, int y, int z);
    }

    public static boolean isPortal(BlockState state) {
        return state.is(Blocks.NETHER_PORTAL);
    }

    /** The pure rule: on, a guard (or its horse), and not on its way after a player. */
    public static boolean applies(boolean enabled, boolean guardOrMount, boolean followingPlayer) {
        return enabled && guardOrMount && !followingPlayer;
    }

    /** A guard on foot, or a horse whose first passenger is a guard. */
    public static boolean applies(Mob mob) {
        Guard guard;
        if (mob instanceof Guard g) guard = g;
        else if (mob instanceof AbstractHorse horse && horse.getFirstPassenger() instanceof Guard rider) guard = rider;
        else return false;
        return applies(GarrisonConfig.AVOID_PORTALS.get(), true, guard.isFollowing() && guard.getOwner() instanceof Player);
    }

    /** Only the horse case: the guard's own evaluator does the same itself, after it has added its ladder nodes. */
    public static boolean appliesToMount(Mob mob) {
        return mob instanceof AbstractHorse && applies(mob);
    }

    private static boolean column(Cells cells, int x, int y, int z, int height) {
        for (int dy = 0; dy < height; dy++) {
            if (cells.portal(x, y + dy, z)) return true;
        }
        return false;
    }

    /** A portal in the column itself. */
    public static boolean inPortal(Cells cells, int x, int y, int z, int height) {
        return inPortal(cells, x, y, z, height, 1);
    }

    /** A portal in the footprint of a body {@code width} cells wide whose lowest-x, lowest-z cell is x, z. */
    public static boolean inPortal(Cells cells, int x, int y, int z, int height, int width) {
        return portalColumns(cells, x, y, z, height, width) > 0;
    }

    /** How many of the footprint's columns hold a portal. */
    public static int portalColumns(Cells cells, int x, int y, int z, int height, int width) {
        int h = Math.min(Math.max(height, 1), MAX_HEIGHT);
        int w = Math.max(width, 1);
        int count = 0;
        for (int dx = 0; dx < w; dx++) {
            for (int dz = 0; dz < w; dz++) {
                if (column(cells, x + dx, y, z + dz, h)) count++;
            }
        }
        return count;
    }

    /** A portal in the column or in one of the four beside it. */
    public static boolean nearPortal(Cells cells, int x, int y, int z, int height) {
        return nearPortal(cells, x, y, z, height, 1);
    }

    /** A portal in the footprint or in the cells that touch its four sides (not its corners). */
    public static boolean nearPortal(Cells cells, int x, int y, int z, int height, int width) {
        int h = Math.min(Math.max(height, 1), MAX_HEIGHT);
        int w = Math.max(width, 1);
        if (inPortal(cells, x, y, z, height, w)) return true;
        for (int i = 0; i < w; i++) {
            if (column(cells, x - 1, y, z + i, h) || column(cells, x + w, y, z + i, h)
                    || column(cells, x + i, y, z - 1, h) || column(cells, x + i, y, z + w, h)) return true;
        }
        return false;
    }

    /** A portal in any cell the box touches (a box that only touches a cell's face does not count). */
    public static boolean boxInPortal(Cells cells, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        int x1 = (int) Math.floor(maxX - EDGE);
        int y1 = (int) Math.floor(maxY - EDGE);
        int z1 = (int) Math.floor(maxZ - EDGE);
        for (int x = (int) Math.floor(minX); x <= x1; x++) {
            for (int y = (int) Math.floor(minY); y <= y1; y++) {
                for (int z = (int) Math.floor(minZ); z <= z1; z++) {
                    if (cells.portal(x, y, z)) return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether a step of {@code distance} blocks along (dirX, dirZ) takes the box into a portal it is not in yet. A box that is
     * in a portal already may move on (it must be able to walk out); no direction means no step.
     */
    public static boolean stepsIntoPortal(Cells cells, double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
            double dirX, double dirZ, double distance) {
        double length = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (length < 1.0E-6) return false;
        double sx = dirX / length * distance;
        double sz = dirZ / length * distance;
        if (boxInPortal(cells, minX, minY, minZ, maxX, maxY, maxZ)) return false;
        // The whole stretch, not only its end: on ice the distance is longer than a portal is thick.
        return boxInPortal(cells, Math.min(minX, minX + sx), minY, Math.min(minZ, minZ + sz),
                Math.max(maxX, maxX + sx), maxY, Math.max(maxZ, maxZ + sz));
    }

    /**
     * How far a mob that stops pushing now still travels, plus this tick's push: ground friction makes the velocity per tick
     * {@code v * friction + speed}, so a body that keeps going covers {@code (v + speed) / (1 - friction)} blocks before it
     * rests (the steady state of backing off is about 0.275 per tick and 0.33 of slide on plain ground). {@code along} is
     * the part of the current velocity in the direction of the step; a mob moving the other way counts as standing.
     */
    public static double lookahead(double along, double speed, double friction) {
        double f = Math.min(Math.max(friction, 0.0), 0.99);
        return Math.max(STEP_LOOKAHEAD, (Math.max(along, 0.0) + Math.max(speed, 0.0)) / (1.0 - f));
    }

    /** The same for a mob's own box, in the direction of the strafe its move control has just set. */
    public static boolean stepsIntoPortal(Mob mob, float forwards, float right) {
        // The axes of the movement itself (Entity.getInputVector): right is the x input, forwards the z input.
        float sin = Mth.sin(mob.getYRot() * (float) (Math.PI / 180.0));
        float cos = Mth.cos(mob.getYRot() * (float) (Math.PI / 180.0));
        double dx = right * cos - forwards * sin;
        double dz = forwards * cos + right * sin;
        var box = mob.getBoundingBox();
        var level = mob.level();
        double length = Math.sqrt(dx * dx + dz * dz);
        double along = length < 1.0E-6 ? 0.0 : (mob.getDeltaMovement().x * dx + mob.getDeltaMovement().z * dz) / length;
        // As LivingEntity.travel: block friction times 0.91 on the ground, 0.91 in the air.
        double friction = 0.91;
        if (mob.onGround()) {
            friction *= level.getBlockState(mob.getBlockPosBelowThatAffectsMyMovement()).getBlock().getFriction();
        }
        double distance = lookahead(along, mob.getSpeed(), friction);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return stepsIntoPortal((x, y, z) -> isPortal(level.getBlockState(pos.set(x, y, z))),
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, dx, dz, distance);
    }

    /** {@link #filter(Node[], int, Node, Cells, int, int)} for a body one cell wide. */
    public static int filter(Node[] neighbors, int count, Node from, Cells cells, int height) {
        return filter(neighbors, count, from, cells, height, 1);
    }

    /**
     * Removes the neighbours a path must not use, keeping the order; returns the new count. {@code from} is never removed.
     * Rejected: a node whose footprint holds a portal, and a diagonal move whose side positions hold a portal (it clips the
     * block; not checked when leaving from inside a portal). A wide body that stands in a portal may step to a node with no more portal
     * columns in its footprint than it has now, so it can work its way out. A node merely beside a portal stays reachable but costs more, so
     * paths keep their distance where there is room; the malus is raised to at least {@link #NEAR_MALUS}, never lowered or
     * added up. {@code width} is the search's entity width (guard 1, horse 2).
     */
    public static int filter(Node[] neighbors, int count, Node from, Cells cells, int height, int width) {
        int fromInside = portalColumns(cells, from.x, from.y, from.z, height, width);
        boolean fromInPortal = fromInside > 0;
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Node n = neighbors[i];
            int inside = portalColumns(cells, n.x, n.y, n.z, height, width);
            // A wide body that stands in a portal may take a step that is no deeper in: the footprint can still hold the
            // portal after one step out. A body one cell wide never enters a portal column.
            if (inside > 0 && !(width > 1 && fromInside > 0 && inside <= fromInside)) continue;
            int dx = n.x - from.x;
            int dz = n.z - from.z;
            if (!fromInPortal && dx != 0 && dz != 0
                    && (inPortal(cells, n.x, from.y, from.z, height, width) || inPortal(cells, from.x, from.y, n.z, height, width)
                    || inPortal(cells, n.x, n.y, from.z, height, width) || inPortal(cells, from.x, n.y, n.z, height, width))) continue;
            if (n.costMalus >= 0.0F && n.costMalus < NEAR_MALUS && nearPortal(cells, n.x, n.y, n.z, height, width)) n.costMalus = NEAR_MALUS;
            neighbors[kept++] = n;
        }
        return kept;
    }
}
