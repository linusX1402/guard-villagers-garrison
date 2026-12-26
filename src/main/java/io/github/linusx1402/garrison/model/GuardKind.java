package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/**
 * The kind of a guard, derived from ownership (the stored commander) and settlement membership. This is the one
 * place that derives it; other code asks {@link #of(GuardDuty)} instead of combining the two itself.
 */
public enum GuardKind implements StringRepresentable {
    /** Member of a settlement, no owner. */
    VILLAGE(false, true),
    /** Member of a settlement, owned by a player. */
    SETTLEMENT_OWNED(true, true),
    /** Owned by a player, not a member of any settlement. */
    PERSONAL(true, false),
    /** Neither owned nor a member. */
    STRAY(false, false);

    public static final Codec<GuardKind> CODEC = StringRepresentable.fromEnum(GuardKind::values);
    public static final StreamCodec<ByteBuf, GuardKind> STREAM_CODEC = ByteBufCodecs.enumCodec(GuardKind.class, GuardKind::ordinal);

    private final boolean owned;
    private final boolean member;

    GuardKind(boolean owned, boolean member) {
        this.owned = owned;
        this.member = member;
    }

    public static GuardKind of(boolean owned, boolean member) {
        if (member) return owned ? SETTLEMENT_OWNED : VILLAGE;
        return owned ? PERSONAL : STRAY;
    }

    /** A guard that only has a leader (no stored commander) is not owned; a pending village guard is not a member yet. */
    public static GuardKind of(GuardDuty duty) {
        return of(duty.owner().isPresent(), duty.membership().isMember());
    }

    public boolean isMember() {
        return member;
    }

    public boolean isOwned() {
        return owned;
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
