package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.LevelRideGrid;
import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.pathfinder.Path;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Measures real paths with probe entities, the way a ridden mount and a walking guard would travel them.
 *
 * <p>Why probes: the vanilla pathfinder knows what a horse can cross (fences, doors, ladders, drops) better than any copy
 * of its rules. The probes are created but never added to the level, so they tick nothing, persist nothing and are
 * garbage once the call returns. A probe is marked on the ground because {@code createPath} refuses a mob in the air.
 * Nothing here loads chunks: a start or end in a chunk that is not ready yields an empty result.
 */
public final class RideProbe {
    /** Longest leg a probe measures; the follow range is raised to the leg but never past this (also the node budget). */
    public static final int MAX_LEG = 96;

    /** Most nodes a horse search visits, whatever its path length limit: the cost of one search. */
    private static final float HORSE_NODES = 4608.0F;

    private RideProbe() {}

    /** A measured path: its nodes (feet positions) and walked length. */
    public record Measured(List<BlockPos> nodes, double length) {}

    /** Length of the horse path from {@code from} to {@code to}, empty when none reaches the target or a chunk is unloaded. */
    public static OptionalDouble horsePathLength(ServerLevel level, BlockPos from, BlockPos to) {
        return mountPathLength(level, from, to, MountKind.HORSE);
    }

    /** {@link #horsePathLength} with a probe of the given kind (its width, step height and headroom). */
    public static OptionalDouble mountPathLength(ServerLevel level, BlockPos from, BlockPos to, MountKind kind) {
        AbstractHorse mount = switch (kind) {
            case HORSE -> EntityTypes.HORSE.create(level, EntitySpawnReason.COMMAND);
            case DONKEY -> EntityTypes.DONKEY.create(level, EntitySpawnReason.COMMAND);
            case MULE -> EntityTypes.MULE.create(level, EntitySpawnReason.COMMAND);
            case CAMEL -> EntityTypes.CAMEL.create(level, EntitySpawnReason.COMMAND);
        };
        if (mount == null) return OptionalDouble.empty();
        // No rider on the probe, but one on the real mount: plan with its height.
        return MountedPath.withHeight(kind.headroom(), () -> measure(level, mount, from, to, kind.headroom()))
                .map(m -> OptionalDouble.of(m.length())).orElse(OptionalDouble.empty());
    }

    /** The foot path of a probe guard (ladders count, it uses {@link GuardNavigation}), empty when none or unloaded. */
    public static Optional<Measured> footPath(ServerLevel level, BlockPos from, BlockPos to) {
        Guard guard = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
        if (guard == null) return Optional.empty();
        return measure(level, guard, from, to, 0);
    }

    public static OptionalDouble footPathLength(ServerLevel level, BlockPos from, BlockPos to) {
        return footPath(level, from, to).map(m -> OptionalDouble.of(m.length())).orElse(OptionalDouble.empty());
    }

    /** Whether one search can measure the leg: its follow range (leg plus 16) stays within {@link #MAX_LEG}. */
    public static boolean fitsOneSearch(BlockPos from, BlockPos to) {
        return legRange(from, to) <= MAX_LEG;
    }

    private static int legRange(BlockPos from, BlockPos to) {
        return (int) Math.ceil(Math.sqrt(from.distSqr(to))) + 16;
    }

    /** @param headroom 0 for a guard on foot, else the probe is a mount that needs this many free blocks. */
    private static Optional<Measured> measure(ServerLevel level, Mob probe, BlockPos from, BlockPos to, int headroom) {
        boolean wide = headroom > 0;
        if (!LevelRideGrid.isReady(level, from) || !LevelRideGrid.isReady(level, to)) return Optional.empty();
        int leg = legRange(from, to);
        if (leg > MAX_LEG) return Optional.empty();
        // Room for a detour: a path up to about twice the straight line is judged, the range stays within one search.
        leg = Math.min(MAX_LEG, 2 * (leg - 16) + 32);
        var follow = probe.getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null) follow.setBaseValue(Math.max(follow.getBaseValue(), leg));
        // A probe never ticks, so the dirty attribute alone would not raise the node budget of its pathfinder.
        probe.getNavigation().setRequiredPathLength(Math.max(leg, (float) (follow == null ? leg : follow.getBaseValue())));
        if (wide) {
            // Vanilla overwrites a node's walked distance from every neighbour that looks at it, so a winding search counts
            // too long and gives up well before the real limit. The limit is therefore far above any detour the tolerance
            // allows, and the node budget (16 per block of the limit) is brought back to a fixed one.
            float limit = 3.0F * leg + 64.0F;
            probe.getNavigation().setRequiredPathLength(limit);
            probe.getNavigation().setMaxVisitedNodesMultiplier(HORSE_NODES / (16.0F * limit));
        }
        double px = from.getX() + 0.5;
        double pz = from.getZ() + 0.5;
        Set<BlockPos> targets = null;
        if (wide) {
            // A 2 x 2 mount: its path node is the corner of a footprint, so aim at every footprint around the target that
            // passes the rule, and start in one around the start.
            var grid = new LevelRideGrid(level);
            BlockPos start = footprintAround(grid, from, headroom);
            if (start != null) {
                px = start.getX() + 1.0;
                pz = start.getZ() + 1.0;
            }
            targets = new HashSet<>();
            for (int cx = to.getX() - 1; cx <= to.getX(); cx++) {
                for (int cz = to.getZ() - 1; cz <= to.getZ(); cz++) {
                    if (Rideable.footprintPasses(grid, cx, to.getY(), cz, headroom)) targets.add(new BlockPos(cx, to.getY(), cz));
                }
            }
            if (targets.isEmpty()) targets = null;
        }
        probe.snapTo(px, from.getY(), pz, 0.0F, 0.0F);
        probe.setOnGround(true);
        Path path = targets != null ? probe.getNavigation().createPath(targets, 0) : probe.getNavigation().createPath(to, 0);
        if (path == null || !path.canReach()) return Optional.empty();
        List<BlockPos> nodes = new ArrayList<>(path.getNodeCount());
        double length = 0;
        BlockPos prev = from;
        for (int i = 0; i < path.getNodeCount(); i++) {
            BlockPos node = path.getNode(i).asBlockPos();
            length += Math.sqrt(prev.distSqr(node));
            nodes.add(node);
            prev = node;
        }
        return Optional.of(new Measured(nodes, length));
    }

    /** The corner of a passing footprint around the node, or null when none passes. */
    private static BlockPos footprintAround(Rideable.Grid grid, BlockPos node, int headroom) {
        for (int cx = node.getX() - 1; cx <= node.getX(); cx++) {
            for (int cz = node.getZ() - 1; cz <= node.getZ(); cz++) {
                if (Rideable.footprintPasses(grid, cx, node.getY(), cz, headroom)) return new BlockPos(cx, node.getY(), cz);
            }
        }
        return null;
    }
}
