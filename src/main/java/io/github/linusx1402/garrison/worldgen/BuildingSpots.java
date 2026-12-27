package io.github.linusx1402.garrison.worldgen;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Where the guards of a settlement's garrison buildings stand: the {@code guard_spawn} markers of the barracks, guard towers
 * and armouries in the saved structure starts, worked out like world generation does. Reads loaded chunks only and never
 * loads or generates one, so it also works for villages of worlds made before the buildings had records.
 */
public final class BuildingSpots {
    private BuildingSpots() {}

    /** One guard spot of a building; {@code armoury} spots give the armoury gear. */
    public record Spot(BlockPos pos, boolean armoury) {}

    /**
     * The spots that belong to the settlement, or empty when no village structure start is in a loaded chunk within its
     * radius (unknown, not "none"). A start holds all pieces of its village, so one loaded start gives the whole village.
     * Also empty while a spot's chunk or its entities are not loaded: its guards cannot be seen, and in a chunk that was never
     * generated they do not exist yet but will.
     */
    public static Optional<List<Spot>> of(ServerLevel level, GarrisonData data, Settlement settlement) {
        int radius = GarrisonConfig.SETTLEMENT_RADIUS.get();
        BlockPos c = settlement.center();
        // a start lies in its start chunk; a village reaches a bit past the radius, so look one chunk further
        int minX = (c.getX() - radius >> 4) - 1, maxX = (c.getX() + radius >> 4) + 1;
        int minZ = (c.getZ() - radius >> 4) - 1, maxZ = (c.getZ() + radius >> 4) + 1;
        boolean found = false;
        List<Spot> spots = new ArrayList<>();
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (StructureStart start : chunk.getAllStarts().values()) {
                    if (start == null || start.getPieces().isEmpty()) continue;
                    found |= collect(level, data, settlement, start, spots);
                }
            }
        }
        for (Spot spot : spots) {
            if (level.getChunkSource().getChunkNow(spot.pos().getX() >> 4, spot.pos().getZ() >> 4) == null
                    || !level.areEntitiesLoaded(ChunkPos.pack(spot.pos()))) return Optional.empty();
        }
        return found ? Optional.of(List.copyOf(spots)) : Optional.empty();
    }

    /** Adds the spots of the start that belong to the settlement; true when the start is a village. */
    private static boolean collect(ServerLevel level, GarrisonData data, Settlement settlement, StructureStart start, List<Spot> out) {
        boolean village = false;
        for (StructurePiece piece : start.getPieces()) {
            if (!(piece instanceof PoolElementStructurePiece pool)) continue;
            String id = VillagePieces.templateId(pool.getElement());
            if (id == null) continue;
            GarrisonQuota.Classified kind = GarrisonQuota.classify(id);
            village |= kind.kind() != GarrisonQuota.Kind.OTHER || id.startsWith("minecraft:village/");
            if (kind.kind() != GarrisonQuota.Kind.BUILDING || kind.type().equals("stable")) continue;
            if (!(pool.getElement() instanceof SinglePoolElement single)) continue;
            boolean armoury = kind.type().equals("armoury");
            for (StructureTemplate.StructureBlockInfo marker : single.getDataMarkers(
                    level.getStructureTemplateManager(), pool.getPosition(), pool.getRotation(), true)) {
                if (marker.nbt() == null || !GuardSpawns.MARKER.equals(marker.nbt().getStringOr("metadata", ""))) continue;
                BlockPos pos = marker.pos();
                if (data.settlementAt(level.dimension(), pos).map(s -> s.id().equals(settlement.id())).orElse(false)) {
                    out.add(new Spot(pos, armoury));
                }
            }
        }
        return village;
    }
}
