package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** A region in block coordinates. Plain integers keep the geometry free of Minecraft classes at run time. */
public sealed interface Area permits RectArea, CircleArea {
    Codec<Area> CODEC = AreaType.CODEC.dispatch("type", Area::type, AreaType::codec);


    StreamCodec<ByteBuf, Area> STREAM_CODEC = StreamCodec.of(
            (buf, area) -> {
                switch (area) {
                    case RectArea r -> {
                        buf.writeByte(0);
                        RectArea.STREAM_CODEC.encode(buf, r);
                    }
                    case CircleArea c -> {
                        buf.writeByte(1);
                        CircleArea.STREAM_CODEC.encode(buf, c);
                    }
                }
            },
            buf -> switch (buf.readByte()) {
                case 0 -> RectArea.STREAM_CODEC.decode(buf);
                case 1 -> CircleArea.STREAM_CODEC.decode(buf);
                default -> throw new io.netty.handler.codec.DecoderException("Unknown area type");
            });

    AreaType type();

    boolean contains(int x, int y, int z);

    /** 0 inside; otherwise the Euclidean distance to the shape. */
    double distance(int x, int y, int z);

    /** Smallest block-coordinate box around the shape: minX, minY, minZ, maxX, maxY, maxZ. */
    int[] bounds();
}
