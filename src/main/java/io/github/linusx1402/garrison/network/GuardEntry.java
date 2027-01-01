package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardRole;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One loaded guard as the viewer may see it. {@code name} is the custom name, empty for the default one.
 * {@code commanderName} is empty for an unclaimed guard. The two permission flags are what the server would
 * allow right now; they only decide which buttons to draw. {@code equipment} is the look for the 3D preview.
 * {@code routeId} is the patrol route the guard was assigned (empty = the first one). {@code status} holds the
 * state flags (stuck, and later ones).
 */
public record GuardEntry(int entityId, String name, GuardRole role, Optional<UUID> territoryId, String commanderName,
                         GuardVitals vitals, Relation relation, boolean maySimple, boolean mayFull,
                         boolean away, GuardEquipment equipment, Optional<UUID> routeId, GuardStatus status,
                         io.github.linusx1402.garrison.naming.GuardGender gender) {
    /** Gender not known (old callers and tests): they. */
    public GuardEntry(int entityId, String name, GuardRole role, Optional<UUID> territoryId, String commanderName,
                      GuardVitals vitals, Relation relation, boolean maySimple, boolean mayFull,
                      boolean away, GuardEquipment equipment, Optional<UUID> routeId, GuardStatus status) {
        this(entityId, name, role, territoryId, commanderName, vitals, relation, maySimple, mayFull, away, equipment, routeId, status,
                io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL);
    }

    public float health() {
        return vitals.health();
    }

    public float maxHealth() {
        return vitals.maxHealth();
    }

    public enum Relation {
        OWN, UNCLAIMED, OTHER;

        public static final StreamCodec<ByteBuf, Relation> STREAM_CODEC = ByteBufCodecs.enumCodec(Relation.class, Relation::ordinal);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, GuardEntry> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GuardEntry::entityId,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), GuardEntry::name,
            GuardRole.STREAM_CODEC, GuardEntry::role,
            ActionCodecs.OPTIONAL_UUID, GuardEntry::territoryId,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), GuardEntry::commanderName,
            GuardVitals.STREAM_CODEC, GuardEntry::vitals,
            Relation.STREAM_CODEC, GuardEntry::relation,
            ByteBufCodecs.BOOL, GuardEntry::maySimple,
            ByteBufCodecs.BOOL, GuardEntry::mayFull,
            ByteBufCodecs.BOOL, GuardEntry::away,
            GuardEquipment.STREAM_CODEC, GuardEntry::equipment,
            ActionCodecs.OPTIONAL_UUID, GuardEntry::routeId,
            GuardStatus.STREAM_CODEC, GuardEntry::status,
            io.github.linusx1402.garrison.naming.GuardGender.STREAM_CODEC, GuardEntry::gender,
            GuardEntry::new);
}
