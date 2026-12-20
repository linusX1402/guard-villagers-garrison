package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Vertical cylinder: block offsets from the centre within {@code radius}, boundary included, between minY and maxY. */
public record CircleArea(int centerX, int centerZ, int radius, int minY, int maxY) implements Area {

    public static final MapCodec<CircleArea> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.INT.fieldOf("center_x").forGetter(CircleArea::centerX),
            Codec.INT.fieldOf("center_z").forGetter(CircleArea::centerZ),
            Codec.INT.fieldOf("radius").forGetter(CircleArea::radius),
            Codec.INT.fieldOf("min_y").forGetter(CircleArea::minY),
            Codec.INT.fieldOf("max_y").forGetter(CircleArea::maxY)).apply(i, CircleArea::of));

    public static final StreamCodec<ByteBuf, CircleArea> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CircleArea::centerX, ByteBufCodecs.VAR_INT, CircleArea::centerZ,
            ByteBufCodecs.VAR_INT, CircleArea::radius, ByteBufCodecs.VAR_INT, CircleArea::minY,
            ByteBufCodecs.VAR_INT, CircleArea::maxY, CircleArea::of);

    public CircleArea {
        if (radius < 0) radius = 0;
        if (minY > maxY) { int t = minY; minY = maxY; maxY = t; }
    }

    /** Normalising factory: negative radius becomes 0, heights are ordered. */
    public static CircleArea of(int centerX, int centerZ, int radius, int y1, int y2) {
        return new CircleArea(centerX, centerZ, radius, y1, y2);
    }

    @Override
    public AreaType type() {
        return AreaType.CIRCLE;
    }

    @Override
    public boolean contains(int x, int y, int z) {
        long dx = (long) x - centerX;
        long dz = (long) z - centerZ;
        return dx * dx + dz * dz <= (long) radius * radius && y >= minY && y <= maxY;
    }

    @Override
    public double distance(int x, int y, int z) {
        if (contains(x, y, z)) return 0;
        long dx = (long) x - centerX;
        long dz = (long) z - centerZ;
        double horizontal = Math.max(0, Math.sqrt((double) (dx * dx + dz * dz)) - radius);
        double vertical = RectArea.excess(y, minY, maxY);
        return Math.sqrt(horizontal * horizontal + vertical * vertical);
    }

    @Override
    public int[] bounds() {
        return new int[] {centerX - radius, minY, centerZ - radius, centerX + radius, maxY, centerZ + radius};
    }
}
