package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * The names a settlement has. All three are kept, so the shown one is derived and a fallback never changes the
 * generated name: a player's {@code custom} name wins, else the {@code waystone} name found in the settlement, else
 * the {@code generated} one. Empty means "none".
 */
public record SettlementName(String generated, String waystone, String custom) {
    public static final Codec<SettlementName> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("generated").forGetter(SettlementName::generated),
            Codec.STRING.lenientOptionalFieldOf("waystone", "").forGetter(SettlementName::waystone),
            Codec.STRING.lenientOptionalFieldOf("custom", "").forGetter(SettlementName::custom)).apply(i, SettlementName::new));

    public static SettlementName generated(String name) {
        return new SettlementName(name, "", "");
    }

    /** The name shown everywhere. */
    public String name() {
        return switch (source()) {
            case CUSTOM -> custom;
            case WAYSTONE -> waystone;
            case GENERATED -> generated;
        };
    }

    public NameSource source() {
        if (!custom.isEmpty()) return NameSource.CUSTOM;
        if (!waystone.isEmpty()) return NameSource.WAYSTONE;
        return NameSource.GENERATED;
    }

    public SettlementName withWaystone(String name) {
        return new SettlementName(generated, name, custom);
    }

    public SettlementName withCustom(String name) {
        return new SettlementName(generated, waystone, name);
    }
}
