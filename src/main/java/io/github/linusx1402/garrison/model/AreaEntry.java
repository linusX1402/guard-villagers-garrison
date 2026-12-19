package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;

public record AreaEntry(UUID id, Area area) {
    public static final Codec<AreaEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(AreaEntry::id),
            Area.CODEC.fieldOf("area").forGetter(AreaEntry::area)).apply(i, AreaEntry::new));

    public static final StreamCodec<ByteBuf, AreaEntry> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, AreaEntry::id, Area.STREAM_CODEC, AreaEntry::area, AreaEntry::new);
}
