package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

public enum GuardRole implements StringRepresentable {
    UNASSIGNED, HOME, STAY, AREA, POST, PATROL;

    public static final Codec<GuardRole> CODEC = StringRepresentable.fromEnum(GuardRole::values);
    public static final StreamCodec<ByteBuf, GuardRole> STREAM_CODEC = ByteBufCodecs.enumCodec(GuardRole.class, GuardRole::ordinal);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
