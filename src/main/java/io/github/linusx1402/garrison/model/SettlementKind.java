package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

public enum SettlementKind implements StringRepresentable {
    VILLAGE, BOARD;

    public static final Codec<SettlementKind> CODEC = StringRepresentable.fromEnum(SettlementKind::values);
    public static final StreamCodec<ByteBuf, SettlementKind> STREAM_CODEC = ByteBufCodecs.enumCodec(SettlementKind.class, SettlementKind::ordinal);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
