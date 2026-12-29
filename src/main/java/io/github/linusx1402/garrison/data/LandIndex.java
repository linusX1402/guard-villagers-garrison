package io.github.linusx1402.garrison.data;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.land.SettlementLand;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;

/**
 * Chunk to owner lookup over the claimed chunks, per dimension. Derived, never saved. The order of the first
 * {@link #put} of a settlement is its registration order: on a clash the earlier settlement keeps the chunk.
 */
public final class LandIndex {
    private static final Logger LOGGER = LogUtils.getLogger();

    private record Entry(ResourceKey<Level> dimension, Set<ChunkPos> chunks) {}

    private final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<UUID>> owners = new HashMap<>();
    private final Map<UUID, Entry> entries = new HashMap<>();
    private final Map<UUID, Integer> order = new HashMap<>();
    private int nextOrder;

    /**
     * Indexes the land, replacing an earlier entry of the same settlement (which keeps its registration order).
     * Chunks owned by another settlement are not indexed. Returns the chunks that were dropped for that reason.
     */
    public Set<ChunkPos> put(ResourceKey<Level> dimension, SettlementLand land) {
        UUID id = land.settlementId();
        removeChunks(id);
        order.computeIfAbsent(id, k -> nextOrder++);
        Long2ObjectOpenHashMap<UUID> map = owners.computeIfAbsent(dimension, k -> new Long2ObjectOpenHashMap<>());
        Set<ChunkPos> kept = new HashSet<>();
        Set<ChunkPos> dropped = new HashSet<>();
        for (ChunkPos c : land.chunks()) {
            UUID other = map.putIfAbsent(c.pack(), id);
            if (other == null || other.equals(id)) kept.add(c);
            else dropped.add(c);
        }
        if (!dropped.isEmpty()) {
            LOGGER.warn("Settlement {} loses {} chunk(s) that an earlier settlement already owns", id, dropped.size());
        }
        entries.put(id, new Entry(dimension, kept));
        return dropped;
    }

    public void remove(UUID id) {
        removeChunks(id);
        order.remove(id);
    }

    private void removeChunks(UUID id) {
        Entry old = entries.remove(id);
        if (old == null) return;
        Long2ObjectOpenHashMap<UUID> map = owners.get(old.dimension());
        if (map != null) old.chunks().forEach(c -> map.remove(c.pack(), id));
    }

    public Optional<UUID> owner(ResourceKey<Level> dimension, ChunkPos c) {
        Long2ObjectOpenHashMap<UUID> map = owners.get(dimension);
        return map == null ? Optional.empty() : Optional.ofNullable(map.get(c.pack()));
    }

    /** {@link #paddingOwner(ResourceKey, ChunkPos, ToDoubleFunction)} where the one registered first wins. */
    public Optional<UUID> paddingOwner(ResourceKey<Level> dimension, ChunkPos c) {
        return paddingOwner(dimension, c, id -> 0);
    }

    /**
     * The owner of an unclaimed chunk's claimed neighbour (8 neighbours); with several, the one with the smallest
     * {@code distance}, then the one registered first.
     */
    public Optional<UUID> paddingOwner(ResourceKey<Level> dimension, ChunkPos c, ToDoubleFunction<UUID> distance) {
        Long2ObjectOpenHashMap<UUID> map = owners.get(dimension);
        if (map == null || map.containsKey(c.pack())) return Optional.empty();
        UUID best = null;
        double bestDistance = Double.MAX_VALUE;
        int bestOrder = Integer.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                UUID id = map.get(new ChunkPos(c.x() + dx, c.z() + dz).pack());
                if (id == null || id.equals(best)) continue;
                double d = distance.applyAsDouble(id);
                int o = order.getOrDefault(id, Integer.MAX_VALUE - 1);
                if (d < bestDistance || d == bestDistance && o < bestOrder) {
                    bestDistance = d;
                    bestOrder = o;
                    best = id;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** True when the chunk is unowned and none of its 8 neighbours is owned by a settlement other than {@code except}. */
    public boolean freeFor(ResourceKey<Level> dimension, ChunkPos c, UUID except) {
        Long2ObjectOpenHashMap<UUID> map = owners.get(dimension);
        if (map == null) return true;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                UUID id = map.get(new ChunkPos(c.x() + dx, c.z() + dz).pack());
                if (id != null && !id.equals(except)) return false;
            }
        }
        return true;
    }
}
