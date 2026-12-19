package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;

public record Post(UUID id, BlockPos pos) {
    public static final Codec<Post> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Post::id),
            BlockPos.CODEC.fieldOf("pos").forGetter(Post::pos)).apply(i, Post::new));

    public static final StreamCodec<ByteBuf, Post> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Post::id, BlockPos.STREAM_CODEC, Post::pos, Post::new);
}
