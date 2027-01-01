package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.rules.MountKind;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

/**
 * What a mount looks like for the preview. {@code variant}: for a horse its colour id in the low byte and its markings id
 * in the next byte, 0 for the other kinds. {@code armour}: a copy of the body armour (empty when none).
 */
public record MountLook(MountKind kind, int variant, ItemStack armour, boolean saddled) {
    public MountLook {
        if (armour == null) armour = ItemStack.EMPTY;
    }

    private static final StreamCodec<io.netty.buffer.ByteBuf, MountKind> KIND = ByteBufCodecs.enumCodec(MountKind.class, MountKind::ordinal);

    public static final StreamCodec<RegistryFriendlyByteBuf, MountLook> STREAM_CODEC = StreamCodec.composite(
            KIND, MountLook::kind,
            ByteBufCodecs.VAR_INT, MountLook::variant,
            ItemStack.OPTIONAL_STREAM_CODEC, MountLook::armour,
            ByteBufCodecs.BOOL, MountLook::saddled,
            MountLook::new);

    @Override
    public boolean equals(Object o) {
        return o instanceof MountLook m && kind == m.kind && variant == m.variant && saddled == m.saddled
                && ItemStack.matches(armour, m.armour);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(kind, variant, saddled, armour.getItem());
    }
}
