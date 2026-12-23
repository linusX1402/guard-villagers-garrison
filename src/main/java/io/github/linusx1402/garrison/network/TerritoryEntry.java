package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Territory;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A territory with its owner's display name, whether the viewer may edit it, and its blocked spots and stuck guards. */
public record TerritoryEntry(Territory territory, String ownerName, boolean mayEdit, TerritoryStatus status) {
    public static final StreamCodec<ByteBuf, TerritoryEntry> STREAM_CODEC = StreamCodec.composite(
            Territory.STREAM_CODEC, TerritoryEntry::territory,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), TerritoryEntry::ownerName,
            ByteBufCodecs.BOOL, TerritoryEntry::mayEdit,
            TerritoryStatus.STREAM_CODEC, TerritoryEntry::status,
            TerritoryEntry::new);

    public TerritoryEntry(Territory territory, String ownerName, boolean mayEdit) {
        this(territory, ownerName, mayEdit, TerritoryStatus.NONE);
    }
}
