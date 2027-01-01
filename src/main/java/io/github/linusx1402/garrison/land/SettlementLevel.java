package io.github.linusx1402.garrison.land;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/** Settlement level, in upgrade order. */
public enum SettlementLevel implements StringRepresentable {
    OUTPOST, HAMLET, VILLAGE, TOWN, CASTLE;

    public static final Codec<SettlementLevel> CODEC = StringRepresentable.fromEnum(SettlementLevel::values);
    public static final StreamCodec<ByteBuf, SettlementLevel> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            SettlementLevel::fromOrdinal, SettlementLevel::ordinal);

    private static SettlementLevel fromOrdinal(int ordinal) {
        SettlementLevel[] all = values();
        if (ordinal < 0 || ordinal >= all.length) {
            throw new IllegalArgumentException("Unknown settlement level " + ordinal);
        }
        return all[ordinal];
    }

    public Optional<SettlementLevel> next() {
        SettlementLevel[] all = values();
        return ordinal() + 1 < all.length ? Optional.of(all[ordinal() + 1]) : Optional.empty();
    }

    /** Lower-case name, used in lang keys and data pack file names. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    @Override
    public String getSerializedName() {
        return key();
    }
}
