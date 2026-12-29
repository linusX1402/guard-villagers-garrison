package io.github.linusx1402.garrison.land;

import io.github.linusx1402.garrison.rules.SettlementLevels;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelTable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.world.level.ChunkPos;

/**
 * Land for settlements of old worlds, as a pure plan (no world access). One dimension at a time: the inputs are in
 * registration order, the first settlement wins a contested chunk.
 *
 * <p>Pass 1 gives every settlement the 3x3 around its centre minus chunks already owned. Pass 2 adds each
 * settlement's shape chunks that nobody else owns and joins them to the claim over free chunks; a shape that cannot be
 * reached stays outside. The level is the lowest that fits the chunks and the current members.
 */
public final class LandConversion {
    private LandConversion() {}

    /** One settlement to convert. {@code shapeChunks} are the chunks of its areas, posts, patrol points and guard spots. */
    public record Input(UUID id, ChunkPos centre, Set<ChunkPos> shapeChunks, int members, boolean village) {}

    public record Result(Set<ChunkPos> chunks, SettlementLevel level, boolean pending) {}

    public static Map<UUID, Result> plan(List<Input> inOrder, LevelTable table) {
        return plan(inOrder, table, c -> false);
    }

    /** {@code preOwned}: chunks that belong to settlements which already have land. */
    public static Map<UUID, Result> plan(List<Input> inOrder, LevelTable table, Predicate<ChunkPos> preOwned) {
        Map<ChunkPos, UUID> owner = new LinkedHashMap<>();
        Map<UUID, Set<ChunkPos>> claims = new LinkedHashMap<>();
        for (Input in : inOrder) {
            Set<ChunkPos> claim = LandGeometry.initialClaim(in.centre(),
                    1, c -> preOwned.test(c) || owner.containsKey(c));
            claim.forEach(c -> owner.put(c, in.id()));
            claims.put(in.id(), claim);
        }
        for (Input in : inOrder) {
            Set<ChunkPos> claim = claims.get(in.id());
            if (claim.isEmpty()) continue; // landless: the centre chunk is taken
            Set<ChunkPos> wanted = new HashSet<>(claim);
            for (ChunkPos c : in.shapeChunks()) {
                if (!preOwned.test(c) && !otherOwns(owner, c, in.id())) wanted.add(c);
            }
            Predicate<ChunkPos> blocked = c -> preOwned.test(c) || otherOwns(owner, c, in.id());
            Set<ChunkPos> joined = LandGeometry.keepCentrePart(LandGeometry.bridge(wanted, in.centre(), blocked), in.centre());
            joined.forEach(c -> owner.put(c, in.id()));
            claims.put(in.id(), joined);
        }
        Map<UUID, Result> out = new LinkedHashMap<>();
        for (Input in : inOrder) {
            Set<ChunkPos> chunks = claims.get(in.id());
            out.put(in.id(), new Result(chunks, SettlementLevels.fitting(chunks.size(), in.members(), table), in.village()));
        }
        return out;
    }

    private static boolean otherOwns(Map<ChunkPos, UUID> owner, ChunkPos c, UUID self) {
        UUID o = owner.get(c);
        return o != null && !o.equals(self);
    }

    /** Chunks of the block square {@code [minX,maxX] x [minZ,maxZ]}. */
    public static List<ChunkPos> chunksOfBox(int minX, int minZ, int maxX, int maxZ) {
        List<ChunkPos> list = new ArrayList<>();
        for (int x = minX >> 4; x <= maxX >> 4; x++) {
            for (int z = minZ >> 4; z <= maxZ >> 4; z++) list.add(new ChunkPos(x, z));
        }
        return list;
    }
}
