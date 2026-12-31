package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.naming.GuardGenders;
import io.github.linusx1402.garrison.rules.MountKind;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Horse;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The ride of a guard that sits on its own mount, for the 3D preview and the list. {@code mountId}: the mount's entity id.
 * {@code front}: this guard sits in front (and steers). {@code partner}: the other guard on the same camel, empty for a
 * single rider or a camel with a player in front.
 */
public record RideInfo(int mountId, MountLook mount, boolean front, Optional<RidePartner> partner) {
    public RideInfo {
        if (partner == null) partner = Optional.empty();
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, RideInfo> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RideInfo::mountId,
            MountLook.STREAM_CODEC, RideInfo::mount,
            ByteBufCodecs.BOOL, RideInfo::front,
            ByteBufCodecs.optional(RidePartner.STREAM_CODEC), RideInfo::partner,
            RideInfo::new);

    /** The ride of this guard, read on the server. Empty when it does not sit on its linked mount. */
    public static Optional<RideInfo> of(Guard guard) {
        if (!Seats.ridesLinkedMount(guard) || !(guard.getVehicle() instanceof AbstractHorse mount)) return Optional.empty();
        Optional<MountKind> kind = MountKind.of(mount.getType());
        if (kind.isEmpty()) return Optional.empty();
        int variant = mount instanceof Horse horse ? horse.getVariant().getId() & 0xFF | horse.getMarkings().getId() << 8 & 0xFF00 : 0;
        MountLook look = new MountLook(kind.get(), variant, GuardEquipment.previewOf(mount.getItemBySlot(EquipmentSlot.BODY)), mount.isSaddled());
        Optional<RidePartner> partner = Seats.partner(guard).map(other -> new RidePartner(other.getId(),
                other.hasCustomName() ? other.getCustomName().getString() : "", GuardGenders.of(other), GuardVitals.of(other),
                GuardEquipment.of(other)));
        return Optional.of(new RideInfo(mount.getId(), look, mount.getFirstPassenger() == guard, partner));
    }
}
