package io.github.linusx1402.garrison.land;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.ChunkPos;

/** The claimed chunks and level of one settlement. Immutable. */
public record SettlementLand(UUID settlementId, SettlementLevel level, Set<ChunkPos> chunks, boolean footprintPending) {
    // Unbounded: a village keeps all its chunks even over its limit, and a bound here would make the whole save fail.
    private static final Codec<Set<ChunkPos>> CHUNKS = Codec.LONG.listOf().xmap(
            list -> {
                Set<ChunkPos> set = new HashSet<>();
                for (long l : list) {
                    set.add(ChunkPos.unpack(l));
                }
                return set;
            },
            set -> set.stream().map(ChunkPos::pack).sorted().toList());

    public static final Codec<SettlementLand> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("settlement").forGetter(SettlementLand::settlementId),
            SettlementLevel.CODEC.optionalFieldOf("level", SettlementLevel.OUTPOST).forGetter(SettlementLand::level),
            CHUNKS.fieldOf("chunks").forGetter(SettlementLand::chunks),
            Codec.BOOL.optionalFieldOf("footprint_pending", false).forGetter(SettlementLand::footprintPending))
            .apply(i, SettlementLand::new));

    public SettlementLand {
        chunks = Set.copyOf(chunks);
    }

    public boolean contains(ChunkPos c) {
        return chunks.contains(c);
    }

    public SettlementLand withChunks(Set<ChunkPos> c) {
        return new SettlementLand(settlementId, level, c, footprintPending);
    }

    public SettlementLand withLevel(SettlementLevel l) {
        return new SettlementLand(settlementId, l, chunks, footprintPending);
    }

    public SettlementLand withPending(boolean p) {
        return new SettlementLand(settlementId, level, chunks, p);
    }
}
