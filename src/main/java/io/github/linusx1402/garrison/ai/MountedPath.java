package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Path searches of a horse with a guard on it. The horse fits through a two-block gap, the rider's head does not: every
 * search counts the rider ({@link #searchHeight}). A horse that is boxed in by low blocks (mounted there, or slid under an
 * edge) finds no way like that, so it alone may plan with its own height, to the nearest spots with room for the rider.
 */
public final class MountedPath {
    /** How far (blocks) a boxed-in horse looks for the way out, and how many of the nearest spots of each kind the search gets as targets. */
    private static final int EXIT_RADIUS = 8;
    private static final int MAX_EXITS = 48;
    /** Forces the height of the searches made inside {@link #withHeight}. */
    private static final ThreadLocal<Integer> FORCED_HEIGHT = new ThreadLocal<>();

    private MountedPath() {}

    /** The height a search plans with: {@code height}, the mob's own, except for a horse that carries a guard. */
    public static int searchHeight(Mob mob, int height) {
        Integer forced = FORCED_HEIGHT.get();
        if (forced != null) return Math.max(height, forced);
        return carriesGuard(mob) ? Math.max(height, headroom(mob)) : height;
    }

    /** The free blocks this mount and its rider need. */
    private static int headroom(Mob mob) {
        return MountKind.of(mob.getType()).map(MountKind::headroom).orElse(Rideable.HEADROOM);
    }

    /** Runs {@code search} with at least {@code height} blocks of room, whoever rides (0: the mob's own height). */
    public static <T> T withHeight(int height, Supplier<T> search) {
        Integer before = FORCED_HEIGHT.get();
        FORCED_HEIGHT.set(height);
        try {
            return search.get();
        } finally {
            if (before == null) FORCED_HEIGHT.remove();
            else FORCED_HEIGHT.set(before);
        }
    }

    /** {@code normal}: the search as asked for; {@code to}: the same search to other targets, reach 0. */
    public static @Nullable Path search(Mob mob, Supplier<@Nullable Path> normal, Function<Set<BlockPos>, @Nullable Path> to) {
        Path path = normal.get();
        if (!carriesGuard(mob) || path != null && (path.canReach() || path.getNodeCount() > 1)) return path;
        BlockPos node = new BlockPos(mob.getBlockX(), Mth.floor(mob.getY() + 0.5), mob.getBlockZ());
        int headroom = headroom(mob);
        if (!lowNearby(mob.level(), node, headroom)) return path;
        boolean headInside = headInside(mob, node);
        Set<BlockPos> exits = exits(mob.level(), node, headroom);
        if (!exits.isEmpty()) {
            Path out = to.apply(exits);
            // Not boxed in: it already waits as close as it gets, unless the rider's head is in the blocks.
            if (out != null && out.canReach()) return headInside ? out : path;
            out = withHeight(0, () -> to.apply(exits));
            if (out != null && out.canReach()) return out;
        }
        return withHeight(0, normal);
    }

    /**
     * The nearest spots with room for the rider. Preferred with a column to spare towards +x and +z: a horse counts as arrived
     * up to 0.7 blocks early, and there it must not stand on a low node again. Tight ones count too: the roomy ones may be out of reach.
     */
    private static Set<BlockPos> exits(BlockGetter level, BlockPos from, int headroom) {
        List<BlockPos> roomy = new ArrayList<>();
        List<BlockPos> tight = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-EXIT_RADIUS, -1, -EXIT_RADIUS), from.offset(EXIT_RADIUS, 1, EXIT_RADIUS))) {
            if (free(level, pos.below()) && !thin(level, pos) || !room(level, pos, 2, headroom)) continue;
            (room(level, pos, 3, headroom) ? roomy : tight).add(pos.immutable());
        }
        Comparator<BlockPos> nearest = Comparator.comparingDouble(p -> p.distSqr(from));
        return Stream.concat(roomy.stream().sorted(nearest).limit(MAX_EXITS), tight.stream().sorted(nearest).limit(MAX_EXITS))
                .collect(Collectors.toSet());
    }

    /** Whether {@code size} x {@code size} columns from {@code node} towards +x and +z (as path nodes count) are free from the feet to the rider's head. */
    private static boolean room(BlockGetter level, BlockPos node, int size, int headroom) {
        for (int layer = 0; layer < headroom; layer++) {
            for (int x = 0; x < size; x++) {
                for (int z = 0; z < size; z++) {
                    BlockPos pos = node.offset(x, layer, z);
                    if (!free(level, pos) && !(layer == 0 && thin(level, pos))) return false;
                }
            }
        }
        return true;
    }

    /** Low blocks over the node's footprint or the columns next to it: only then can they be what keeps the horse in. */
    private static boolean lowNearby(BlockGetter level, BlockPos node, int headroom) {
        // The rider's cells: from the third one up to the mount's headroom.
        for (int layer = Rideable.HEADROOM - 1; layer < headroom; layer++) {
            for (int x = -1; x <= 2; x++) {
                for (int z = -1; z <= 2; z++) if (!free(level, node.offset(x, layer, z))) return true;
            }
        }
        return false;
    }

    /** Whether a low block reaches into the rider's width around the horse's centre. */
    private static boolean headInside(Mob mob, BlockPos node) {
        double half = mob.getFirstPassenger() == null ? 0.3 : mob.getFirstPassenger().getBbWidth() / 2.0;
        for (int y = node.getY() + Rideable.HEADROOM - 1; y < node.getY() + headroom(mob); y++) {
            for (int x = Mth.floor(mob.getX() - half); x <= Mth.floor(mob.getX() + half); x++) {
                for (int z = Mth.floor(mob.getZ() - half); z <= Mth.floor(mob.getZ() + half); z++) {
                    if (!free(mob.level(), new BlockPos(x, y, z))) return true;
                }
            }
        }
        return false;
    }

    /** A carpet or a few snow layers: a horse stands on it without losing headroom that matters. */
    private static boolean thin(BlockGetter level, BlockPos pos) {
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return !shape.isEmpty() && shape.max(Direction.Axis.Y) <= 0.25;
    }

    private static boolean free(BlockGetter level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static boolean carriesGuard(Mob mob) {
        return mob instanceof AbstractHorse && mob.getFirstPassenger() instanceof Guard;
    }
}
