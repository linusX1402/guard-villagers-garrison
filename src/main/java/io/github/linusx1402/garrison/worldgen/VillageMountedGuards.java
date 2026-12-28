package io.github.linusx1402.garrison.worldgen;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.rules.MountedSpawnSpot;
import io.github.linusx1402.garrison.rules.Rideable;
import io.github.linusx1402.garrison.worldgen.HorsePens.PieceRef;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * Puts a mounted guard next to the horse pens of a village (called from {@code StructureStartMixin}).
 *
 * <p>It runs after all pieces of a chunk are placed, so no later piece can bury the guard. It runs once per chunk of the
 * village: {@link MountedSpawnSpot#ownerChunk} names, from the boxes of the village's open ground
 * ({@link HorsePens#openGround}) alone, the one chunk that searches for a pen's spot, so a pen gets one guard at most. A
 * village without such a piece gets no guard. A desert village also gets a camel pair (driver and gunner) at the vanilla
 * camel piece, after the horse pens and within the same count; the pair of a desert garrison stable counts as one of them. Runs on worldgen threads: no saved data, no blocks outside the chunk box.
 */
public final class VillageMountedGuards {
    private static final Logger LOGGER = LogUtils.getLogger();

    private VillageMountedGuards() {}

    public static void afterStructure(Supplier<List<PieceRef>> refs, WorldGenLevel level, BoundingBox chunkBB) {
        try {
            List<PieceRef> pieces = refs.get();
            if (!GarrisonConfig.MOUNTED_GUARDS_IN_VILLAGES.get() || HorsePens.zombieVillage(pieces)) return;
            int radius = GarrisonConfig.MOUNTED_SPAWN_SEARCH_RADIUS.get();
            ChunkPos chunk = new ChunkPos(chunkBB.minX() >> 4, chunkBB.minZ() >> 4);
            List<BoundingBox> ground = HorsePens.openGround(pieces);
            List<HorsePens.MountedPen> pens = HorsePens.mountedPens(pieces, GarrisonConfig.MOUNTED_GUARDS_PER_VILLAGE.get(),
                    GarrisonConfig.STABLE_GUARD_MOUNTED.get());
            List<BoundingBox> taken = new ArrayList<>();
            for (HorsePens.MountedPen mountedPen : pens) {
                BoundingBox pen = mountedPen.box();
                int headroom = mountedPen.kind().headroom();
                if (!MountedSpawnSpot.ownerChunk(pen, ground, radius).map(chunk::equals).orElse(false)) continue;
                var spot = MountedSpawnSpot.find(pen, ground, radius, chunkBB, without(new WorldGenGrid(level, chunkBB), taken),
                        headroom);
                if (spot.isEmpty()) {
                    LOGGER.debug("No spot for a {} next to the pen {}", mountedPen.kind(), pen);
                    continue;
                }
                spawnAt(level, spot.get(), mountedPen.kind());
                BlockPos s = spot.get();
                taken.add(new BoundingBox(s.getX(), s.getY(), s.getZ(), s.getX() + 1, s.getY() + headroom - 1,
                        s.getZ() + 1));
            }
        } catch (RuntimeException e) {
            // never break world generation over a guard
            LOGGER.error("Could not spawn mounted guards in chunk {}", chunkBB, e);
        }
    }

    private static void spawnAt(WorldGenLevel level, BlockPos spot, MountKind kind) {
        RandomSource random = RandomSource.create(spot.asLong() ^ level.getSeed());
        // the spot is the lowest corner of a 2 x 2 footprint, the horse stands in its middle
        Vec3 pos = new Vec3(spot.getX() + 1, spot.getY(), spot.getZ() + 1);
        float yaw = random.nextFloat() * 360f;
        if (kind == MountKind.CAMEL) GuardSpawns.spawnCamelPair(level, pos, yaw, random);
        else GuardSpawns.spawnMountedGuard(level, pos, yaw, MountKind.HORSE, random);
    }

    /** {@code grid} with the footprints of guards spawned in this call blocked, so two near pens do not share a spot. */
    private static Rideable.Grid without(Rideable.Grid grid, List<BoundingBox> taken) {
        return (x, y, z) -> taken.stream().anyMatch(box -> box.isInside(x, y, z)) ? Rideable.Kind.SOLID : grid.kind(x, y, z);
    }
}
