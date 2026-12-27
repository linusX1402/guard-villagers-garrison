package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Keeps guards (also on a horse) out of nether portals when they plan a path on their own. Why at path level: a stroll,
 * a patrol and a fight all end in a path search, so one filter on the neighbours of a search covers every goal, base mod
 * included. Following a player is exempt; being pushed or led is not a path and is not covered.
 * <p>
 * A node is rejected when its own column or one of the four columns beside it holds a portal. The ring is what keeps
 * path smoothing and corner cutting honest: two planned nodes around a corner can be joined by a diagonal line that
 * passes the corner of the fourth cell, and a 1.4 wide horse reaches 0.7 blocks, which is still short of a portal slab
 * one cell away. Standing in or beside a portal, only moves into a portal column itself are rejected, so a guard that is
 * already there can always walk out.
 */
public final class PortalAvoid {
    /** At most this many blocks of the body are looked at per column. */
    private static final int MAX_HEIGHT = 3;
    private static final int[][] RING = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};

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
        return column(cells, x, y, z, Math.min(Math.max(height, 1), MAX_HEIGHT));
    }

    /** A portal in the column or in one of the four beside it. */
    public static boolean nearPortal(Cells cells, int x, int y, int z, int height) {
        int h = Math.min(Math.max(height, 1), MAX_HEIGHT);
        for (int[] d : RING) {
            if (column(cells, x + d[0], y, z + d[1], h)) return true;
        }
        return false;
    }

    /** Removes the neighbours a path must not use, keeping the order; returns the new count. {@code from} is never removed. */
    public static int filter(Node[] neighbors, int count, Node from, Cells cells, int height) {
        boolean inZone = nearPortal(cells, from.x, from.y, from.z, height);
        int kept = 0;
        for (int i = 0; i < count; i++) {
            Node n = neighbors[i];
            boolean bad = inZone ? inPortal(cells, n.x, n.y, n.z, height) : nearPortal(cells, n.x, n.y, n.z, height);
            if (!bad) neighbors[kept++] = n;
        }
        return kept;
    }
}
