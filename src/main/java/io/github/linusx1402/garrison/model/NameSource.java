package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** Where a settlement's shown name comes from. Priority: CUSTOM over WAYSTONE over GENERATED. */
public enum NameSource implements StringRepresentable {
    GENERATED, WAYSTONE, CUSTOM;

    public static final Codec<NameSource> CODEC = StringRepresentable.fromEnum(NameSource::values);
    public static final StreamCodec<ByteBuf, NameSource> STREAM_CODEC = ByteBufCodecs.enumCodec(NameSource.class, NameSource::ordinal);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
