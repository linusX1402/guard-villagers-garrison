package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import java.util.Locale;
import net.minecraft.util.StringRepresentable;

public enum Activity implements StringRepresentable {
    TRADE, CURE, HOSTILE_KILL, RAID;

    public static final Codec<Activity> CODEC = StringRepresentable.fromEnum(Activity::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
