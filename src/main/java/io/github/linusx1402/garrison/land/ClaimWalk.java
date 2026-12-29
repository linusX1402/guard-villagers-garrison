package io.github.linusx1402.garrison.land;

import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;

/**
 * Pure helpers for guards that walk over a settlement's claimed chunks: how far a block is from the claim, which chunk
 * to walk to, and which claimed chunk is nearest. Work on any shape, with no world access, so nothing here loads a chunk.
 */
public final class ClaimWalk {
    /** Draws of a random chunk before giving up when the drawn chunks are not loaded. */
    public static final int PICK_ATTEMPTS = 4;

    private ClaimWalk() {}

    /** Horizontal blocks from the position to the nearest claimed chunk's block square; 0 inside the claim, infinity for an empty claim. */
    public static double distanceToClaim(BlockPos pos, Set<ChunkPos> claim) {
        if (claim.contains(LandGeometry.of(pos))) return 0;
        double best = Double.POSITIVE_INFINITY;
        for (ChunkPos c : claim) best = Math.min(best, distanceToChunk(pos.getX(), pos.getZ(), c));
        return best;
    }

    /** The claimed chunk nearest to the position (the one holding it when inside); empty for an empty claim. */
    public static Optional<ChunkPos> nearestChunk(BlockPos pos, Set<ChunkPos> claim) {
        ChunkPos here = LandGeometry.of(pos);
        if (claim.contains(here)) return Optional.of(here);
        ChunkPos best = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (ChunkPos c : claim) {
            double d = distanceToChunk(pos.getX(), pos.getZ(), c);
            if (d < bestDistance) {
                bestDistance = d;
                best = c;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * A random claimed chunk, every chunk equally likely, among the loaded ones: draws at most {@link #PICK_ATTEMPTS}
     * times and returns empty when every draw was not loaded. Allocates nothing.
     */
    public static Optional<ChunkPos> pickChunk(Set<ChunkPos> claim, RandomSource random, Predicate<ChunkPos> loaded) {
        if (claim.isEmpty()) return Optional.empty();
        for (int attempt = 0; attempt < PICK_ATTEMPTS; attempt++) {
            int index = random.nextInt(claim.size());
            ChunkPos picked = null;
            for (ChunkPos c : claim) {
                if (index-- == 0) {
                    picked = c;
                    break;
                }
            }
            if (picked != null && loaded.test(picked)) return Optional.of(picked);
        }
        return Optional.empty();
    }

    /** A random block column of the chunk. */
    public static BlockPos randomColumn(ChunkPos chunk, RandomSource random, int y) {
        return new BlockPos(chunk.getMinBlockX() + random.nextInt(16), y, chunk.getMinBlockZ() + random.nextInt(16));
    }

    /** Blocks kept between a return target and the chunk border: a guard stops up to a block short of its goal. */
    public static final int INSET = 2;

    /** The block of the chunk's square nearest to the position, kept {@link #INSET} blocks inside, at the position's height. */
    public static BlockPos clampInto(BlockPos pos, ChunkPos chunk) {
        return new BlockPos(clamp(pos.getX(), chunk.getMinBlockX() + INSET, 15 - 2 * INSET), pos.getY(), clamp(pos.getZ(), chunk.getMinBlockZ() + INSET, 15 - 2 * INSET));
    }

    private static int clamp(int v, int min) {
        return clamp(v, min, 15);
    }

    private static int clamp(int v, int min, int span) {
        return Math.max(min, Math.min(min + span, v));
    }

    private static double distanceToChunk(int x, int z, ChunkPos c) {
        int dx = x - clamp(x, c.getMinBlockX());
        int dz = z - clamp(z, c.getMinBlockZ());
        return Math.hypot(dx, dz);
    }
}
