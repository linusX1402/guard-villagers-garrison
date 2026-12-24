package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One area of a territory. The server stores a name ("Area n" by default); areas saved before names existed get a
 * default name when the territory loads (see {@link Territory}). A blank name is shown as "Area n".
 */
public record AreaEntry(UUID id, Area area, String name) {
    public static final Codec<AreaEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(AreaEntry::id),
            Area.CODEC.fieldOf("area").forGetter(AreaEntry::area),
            Codec.STRING.optionalFieldOf("name", "").forGetter(AreaEntry::name)).apply(i, AreaEntry::new));

    public static final StreamCodec<ByteBuf, AreaEntry> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, AreaEntry::id, Area.STREAM_CODEC, AreaEntry::area,
            ByteBufCodecs.stringUtf8(Limits.NAME_LENGTH), AreaEntry::name, AreaEntry::new);

    public AreaEntry {
        if (name == null) name = "";
    }

    public AreaEntry(UUID id, Area area) {
        this(id, area, "");
    }

    public AreaEntry withName(String name) {
        return new AreaEntry(id, area, name);
    }
}
