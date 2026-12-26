package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

public enum GuardRole implements StringRepresentable {
    UNASSIGNED, HOME, STAY, AREA, POST, PATROL,
    /** Guards its owner's camp area (spec Phase 4). Appended: the stream codec uses the ordinal. */
    CAMP,
    /** Holds a post of its owner's camp. */
    CAMP_POST,
    /** Walks the patrol route of its owner's camp. Appended: the stream codec uses the ordinal. */
    CAMP_ROUTE;

    /** The three camp roles: the guard's zone comes from its owner's camp, not from a territory. */
    public boolean isCamp() {
        return this == CAMP || this == CAMP_POST || this == CAMP_ROUTE;
    }

    public static final Codec<GuardRole> CODEC = StringRepresentable.fromEnum(GuardRole::values);
    public static final StreamCodec<ByteBuf, GuardRole> STREAM_CODEC = ByteBufCodecs.enumCodec(GuardRole.class, GuardRole::ordinal);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
