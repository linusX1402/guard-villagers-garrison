package io.github.linusx1402.garrison.model;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Box with inclusive corners. The constructor orders the corners, so any two corners work. */
public record RectArea(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) implements Area {

    public static final MapCodec<RectArea> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            com.mojang.serialization.Codec.INT.fieldOf("min_x").forGetter(RectArea::minX),
            com.mojang.serialization.Codec.INT.fieldOf("min_y").forGetter(RectArea::minY),
            com.mojang.serialization.Codec.INT.fieldOf("min_z").forGetter(RectArea::minZ),
            com.mojang.serialization.Codec.INT.fieldOf("max_x").forGetter(RectArea::maxX),
            com.mojang.serialization.Codec.INT.fieldOf("max_y").forGetter(RectArea::maxY),
            com.mojang.serialization.Codec.INT.fieldOf("max_z").forGetter(RectArea::maxZ)).apply(i, RectArea::of));

    public static final StreamCodec<ByteBuf, RectArea> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RectArea::minX, ByteBufCodecs.VAR_INT, RectArea::minY,
            ByteBufCodecs.VAR_INT, RectArea::minZ, ByteBufCodecs.VAR_INT, RectArea::maxX,
            ByteBufCodecs.VAR_INT, RectArea::maxY, ByteBufCodecs.VAR_INT, RectArea::maxZ, RectArea::of);

    public RectArea {
        if (minX > maxX) { int t = minX; minX = maxX; maxX = t; }
        if (minY > maxY) { int t = minY; minY = maxY; maxY = t; }
        if (minZ > maxZ) { int t = minZ; minZ = maxZ; maxZ = t; }
    }

    /** Any two opposite corners. */
    public static RectArea of(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new RectArea(x1, y1, z1, x2, y2, z2);
    }

    @Override
    public AreaType type() {
        return AreaType.RECT;
    }

    @Override
    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }

    @Override
    public double distance(int x, int y, int z) {
        double dx = excess(x, minX, maxX);
        double dy = excess(y, minY, maxY);
        double dz = excess(z, minZ, maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    static long excess(int v, int min, int max) {
        if (v < min) return (long) min - v;
        if (v > max) return (long) v - max;
        return 0;
    }

    @Override
    public int[] bounds() {
        return new int[] {minX, minY, minZ, maxX, maxY, maxZ};
    }

    public int sizeX() { return maxX - minX + 1; }
    public int sizeY() { return maxY - minY + 1; }
    public int sizeZ() { return maxZ - minZ + 1; }
}
