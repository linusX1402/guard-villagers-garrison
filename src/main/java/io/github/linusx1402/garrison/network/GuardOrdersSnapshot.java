package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Limits;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** The small orders view of one guard; {@code territories} belong to the settlement around the guard (maybe none). */
public record GuardOrdersSnapshot(GuardEntry guard, List<TerritoryEntry> territories) {
    public static final StreamCodec<RegistryFriendlyByteBuf, GuardOrdersSnapshot> STREAM_CODEC = StreamCodec.composite(
            GuardEntry.STREAM_CODEC, GuardOrdersSnapshot::guard,
            TerritoryEntry.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.TERRITORIES_PER_SETTLEMENT)), GuardOrdersSnapshot::territories,
            GuardOrdersSnapshot::new);
}
