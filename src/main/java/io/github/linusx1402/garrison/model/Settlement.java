package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** A registered settlement. Its ID and centre never change after registration. */
public record Settlement(UUID id, SettlementKind kind, ResourceKey<Level> dimension, BlockPos center) {
    public static final Codec<Settlement> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Settlement::id),
            SettlementKind.CODEC.fieldOf("kind").forGetter(Settlement::kind),
            Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Settlement::dimension),
            BlockPos.CODEC.fieldOf("center").forGetter(Settlement::center)).apply(i, Settlement::new));

    public static final StreamCodec<ByteBuf, Settlement> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Settlement::id,
            SettlementKind.STREAM_CODEC, Settlement::kind,
            ResourceKey.streamCodec(Registries.DIMENSION), Settlement::dimension,
            BlockPos.STREAM_CODEC, Settlement::center,
            Settlement::new);

    /** Horizontal distance in blocks to {@code pos}, ignoring height. */
    public double horizontalDistance(BlockPos pos) {
        double dx = pos.getX() - center.getX();
        double dz = pos.getZ() - center.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }
}
