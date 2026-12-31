package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.land.VillageFootprint.PieceBox;
import io.github.linusx1402.garrison.worldgen.HorsePens;
import io.github.linusx1402.garrison.worldgen.HorsePens.PieceRef;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;

/**
 * Reads village structure starts out of chunks that are already loaded. Nothing here loads, generates or forces a
 * chunk: the only world access is {@code getChunkNow} (null for a chunk that is not loaded) and the data of the chunk
 * objects handed in.
 */
public final class VillageStarts {
    /** A village start never reaches farther than this many chunks from the chunk that holds the start. */
    static final int REACH_CHUNKS = 10;

    /** The boxes of a village start's pieces (first piece first) and whether it is an abandoned (zombie) village. */
    public record Found(List<PieceBox> boxes, boolean zombie, int firstMinY) {
        /** Without a known height (test seam): the centre falls back to the surface or sea level. */
        public Found(List<PieceBox> boxes, boolean zombie) {
            this(boxes, zombie, Integer.MIN_VALUE);
        }
    }

    private VillageStarts() {}

    /** The start of a village that covers {@code chunk}, found in the loaded chunks within 10 chunks; never loads. */
    public static Optional<Found> startsAround(ServerLevel level, ChunkPos chunk) {
        RegistryAccess access = level.registryAccess();
        Found best = null;
        long bestDistance = Long.MAX_VALUE;
        for (int dx = -REACH_CHUNKS; dx <= REACH_CHUNKS; dx++) {
            for (int dz = -REACH_CHUNKS; dz <= REACH_CHUNKS; dz++) {
                ChunkAccess loaded = level.getChunkSource().getChunkNow(chunk.x() + dx, chunk.z() + dz);
                if (loaded == null) continue;
                Optional<Found> start = startIn(access, loaded);
                if (start.isEmpty() || !touches(overall(start.get().boxes()), chunk)) continue;
                long distance = (long) dx * dx + (long) dz * dz;
                if (distance < bestDistance) {
                    best = start.get();
                    bestDistance = distance;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** The pieces of a valid start in tag {@code minecraft:village} held by this chunk, if any (first such start). */
    public static Optional<Found> startIn(RegistryAccess access, ChunkAccess chunk) {
        Registry<Structure> structures = access.lookupOrThrow(Registries.STRUCTURE);
        for (Map.Entry<Structure, StructureStart> e : chunk.getAllStarts().entrySet()) {
            StructureStart start = e.getValue();
            if (start == null || start.getPieces().isEmpty()) continue;
            if (!structures.wrapAsHolder(e.getKey()).is(StructureTags.VILLAGE)) continue;
            List<PieceRef> refs = new ArrayList<>();
            List<PieceBox> boxes = new ArrayList<>();
            for (StructurePiece piece : start.getPieces()) {
                BoundingBox box = piece.getBoundingBox();
                boxes.add(new PieceBox(box.minX(), box.minZ(), box.maxX(), box.maxZ()));
                String id = piece instanceof PoolElementStructurePiece pool ? VillagePieces.templateId(pool.getElement()) : null;
                refs.add(new PieceRef(id, box));
            }
            return Optional.of(new Found(List.copyOf(boxes), HorsePens.zombieVillage(refs), start.getPieces().get(0).getBoundingBox().minY()));
        }
        return Optional.empty();
    }

    /** True when the chunk holds a start in tag {@code minecraft:village}: all the chunk load event checks. */
    public static boolean holdsVillageStart(RegistryAccess access, ChunkAccess chunk) {
        if (chunk.getAllStarts().isEmpty()) return false;
        return startIn(access, chunk).isPresent();
    }

    /** True when the chunk's structure references name a village start (the start sits in some other chunk). */
    public static boolean centreChunkReferencesVillage(RegistryAccess access, ChunkAccess chunk) {
        Registry<Structure> structures = access.lookupOrThrow(Registries.STRUCTURE);
        for (Map.Entry<Structure, ? extends it.unimi.dsi.fastutil.longs.LongSet> e : chunk.getAllReferences().entrySet()) {
            if (!e.getValue().isEmpty() && structures.wrapAsHolder(e.getKey()).is(StructureTags.VILLAGE)) return true;
        }
        return false;
    }

    /**
     * True when the chunk's village references name a start chunk that is not loaded: the start that covers this chunk may
     * still arrive, so the village waits for it. Never loads.
     */
    public static boolean referencesUnloadedVillageStart(ServerLevel level, ChunkAccess chunk) {
        Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        for (Map.Entry<Structure, ? extends it.unimi.dsi.fastutil.longs.LongSet> e : chunk.getAllReferences().entrySet()) {
            if (e.getValue().isEmpty() || !structures.wrapAsHolder(e.getKey()).is(StructureTags.VILLAGE)) continue;
            for (long packed : e.getValue()) {
                ChunkPos at = ChunkPos.unpack(packed);
                if (level.getChunkSource().getChunkNow(at.x(), at.z()) == null) return true;
            }
        }
        return false;
    }

    /** The box around all pieces (y is not used). */
    public static BoundingBox overall(List<PieceBox> boxes) {
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (PieceBox b : boxes) {
            minX = Math.min(minX, b.minX());
            minZ = Math.min(minZ, b.minZ());
            maxX = Math.max(maxX, b.maxX());
            maxZ = Math.max(maxZ, b.maxZ());
        }
        return new BoundingBox(minX, 0, minZ, maxX, 0, maxZ);
    }

    private static boolean touches(BoundingBox box, ChunkPos chunk) {
        return box.minX() <= chunk.getMaxBlockX() && box.maxX() >= chunk.getMinBlockX()
                && box.minZ() <= chunk.getMaxBlockZ() && box.maxZ() >= chunk.getMinBlockZ();
    }
}
