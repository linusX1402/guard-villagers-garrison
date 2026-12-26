package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A guard post; the server stores a name ("Post n" by default). Only posts saved before names existed have an empty one (screens show "Post n"). */
public record Post(UUID id, BlockPos pos, String name) {
    public static final Codec<Post> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Post::id),
            BlockPos.CODEC.fieldOf("pos").forGetter(Post::pos),
            Codec.STRING.optionalFieldOf("name", "").forGetter(Post::name)).apply(i, Post::new));

    public static final StreamCodec<ByteBuf, Post> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Post::id, BlockPos.STREAM_CODEC, Post::pos,
            ByteBufCodecs.stringUtf8(Limits.NAME_LENGTH), Post::name, Post::new);

    public Post(UUID id, BlockPos pos) {
        this(id, pos, "");
    }

    public Post withName(String name) {
        return new Post(id, pos, name);
    }
}
