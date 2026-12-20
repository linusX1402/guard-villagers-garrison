package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.util.StringRepresentable;

public enum AreaType implements StringRepresentable {
    RECT(() -> RectArea.MAP_CODEC),
    CIRCLE(() -> CircleArea.MAP_CODEC);

    public static final Codec<AreaType> CODEC = StringRepresentable.fromEnum(AreaType::values);

    private final Supplier<MapCodec<? extends Area>> codec;

    AreaType(Supplier<MapCodec<? extends Area>> codec) {
        this.codec = codec;
    }

    MapCodec<? extends Area> codec() {
        return codec.get();
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
