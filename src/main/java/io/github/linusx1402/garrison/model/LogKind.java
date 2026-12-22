package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** What a recent-activity entry records: earnings and penalties, as the board shows them. */
public enum LogKind implements StringRepresentable {
    TRADE, CURE, HOSTILE_KILL, RAID, HURT_VILLAGER, KILL_VILLAGER, KILL_GUARD;

    public static final Codec<LogKind> CODEC = StringRepresentable.fromEnum(LogKind::values);
    public static final StreamCodec<ByteBuf, LogKind> STREAM_CODEC = ByteBufCodecs.enumCodec(LogKind.class, LogKind::ordinal);

    public static LogKind of(Activity activity) {
        return switch (activity) {
            case TRADE -> TRADE;
            case CURE -> CURE;
            case HOSTILE_KILL -> HOSTILE_KILL;
            case RAID -> RAID;
        };
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
