package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.Rideable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.level.pathfinder.Path;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Measures real paths with probe entities, the way a ridden horse and a walking guard would travel them.
 *
 * <p>Why probes: the vanilla pathfinder knows what a horse can cross (fences, doors, ladders, drops) better than any copy
 * of its rules. The probes are created but never added to the level, so they tick nothing, persist nothing and are
 * garbage once the call returns. A probe is marked on the ground because {@code createPath} refuses a mob in the air.
 * Nothing here loads chunks: a start or end in an unloaded chunk yields an empty result.
 */
public final class RideProbe {
    /** Longest leg a probe measures; the follow range is raised to the leg but never past this (also the node budget). */
    public static final int MAX_LEG = 96;

    private RideProbe() {}

    /** A measured path: its nodes (feet positions) and walked length. */
    public record Measured(List<BlockPos> nodes, double length) {}

    /** Length of the horse path from {@code from} to {@code to}, empty when none reaches the target or a chunk is unloaded. */
    public static OptionalDouble horsePathLength(ServerLevel level, BlockPos from, BlockPos to) {
        Horse horse = EntityTypes.HORSE.create(level, EntitySpawnReason.COMMAND);
        if (horse == null) return OptionalDouble.empty();
        // No rider on the probe, but one on the real horse: plan with its height.
        return MountedPath.withHeight(Rideable.HEADROOM, () -> measure(level, horse, from, to)).map(m -> OptionalDouble.of(m.length())).orElse(OptionalDouble.empty());
    }

    /** The foot path of a probe guard (ladders count, it uses {@link GuardNavigation}), empty when none or unloaded. */
    public static Optional<Measured> footPath(ServerLevel level, BlockPos from, BlockPos to) {
        Guard guard = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
        if (guard == null) return Optional.empty();
        return measure(level, guard, from, to);
    }

    public static OptionalDouble footPathLength(ServerLevel level, BlockPos from, BlockPos to) {
        return footPath(level, from, to).map(m -> OptionalDouble.of(m.length())).orElse(OptionalDouble.empty());
    }

    private static Optional<Measured> measure(ServerLevel level, Mob probe, BlockPos from, BlockPos to) {
        if (!level.hasChunkAt(from) || !level.hasChunkAt(to)) return Optional.empty();
        int leg = (int) Math.ceil(Math.sqrt(from.distSqr(to))) + 16;
        if (leg > MAX_LEG) return Optional.empty();
        var follow = probe.getAttribute(Attributes.FOLLOW_RANGE);
        if (follow != null) follow.setBaseValue(Math.max(follow.getBaseValue(), leg));
        probe.snapTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, 0.0F, 0.0F);
        probe.setOnGround(true);
        Path path = probe.getNavigation().createPath(to, 0);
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
}
