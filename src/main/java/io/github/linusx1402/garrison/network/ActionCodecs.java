package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.DecoderException;
import java.util.Optional;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import io.github.linusx1402.garrison.model.Limits;

/** Building blocks for the sealed action types: a tag byte, then the fields of that action. */
final class ActionCodecs {
    static final StreamCodec<ByteBuf, String> NAME = ByteBufCodecs.stringUtf8(Limits.NAME_LENGTH);
    static final StreamCodec<ByteBuf, Optional<UUID>> OPTIONAL_UUID = UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs::optional);

    private ActionCodecs() {}

    /** An unknown tag is a decode error, so a malformed packet never reaches a handler. */
    @SafeVarargs
    static <T> StreamCodec<ByteBuf, T> byTag(ToIntFunction<T> tag, StreamCodec<ByteBuf, ? extends T>... codecs) {
        return new StreamCodec<>() {
            @Override
            @SuppressWarnings("unchecked")
            public void encode(ByteBuf buf, T value) {
                int t = tag.applyAsInt(value);
                buf.writeByte(t);
                ((StreamCodec<ByteBuf, T>) codecs[t]).encode(buf, value);
            }

            @Override
            public T decode(ByteBuf buf) {
                int t = buf.readUnsignedByte();
                if (t >= codecs.length) throw new DecoderException("Unknown action tag " + t);
                return codecs[t].decode(buf);
            }
        };
    }
}
