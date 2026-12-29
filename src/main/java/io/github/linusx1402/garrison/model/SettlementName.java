package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * The names a settlement has. A player's {@code custom} name wins over the {@code generated} one; empty means "none".
 *
 * <p>Old worlds stored a {@code waystone} name that was shown when there was no custom name. It is read once: a
 * settlement that showed it keeps that name as its custom name, and the field is not written again.
 */
public record SettlementName(String generated, String custom) {
    public static final Codec<SettlementName> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("generated").forGetter(SettlementName::generated),
            Codec.STRING.lenientOptionalFieldOf("waystone", "").forGetter(n -> ""),
            Codec.STRING.lenientOptionalFieldOf("custom", "").forGetter(SettlementName::custom))
            .apply(i, (generated, legacyWaystone, custom) ->
                    new SettlementName(generated, custom.isEmpty() ? legacyWaystone : custom)));

    public static SettlementName generated(String name) {
        return new SettlementName(name, "");
    }

    /** The name shown everywhere. */
    public String name() {
        return custom.isEmpty() ? generated : custom;
    }

    public NameSource source() {
        return custom.isEmpty() ? NameSource.GENERATED : NameSource.CUSTOM;
    }

    public SettlementName withCustom(String name) {
        return new SettlementName(generated, name);
    }
}
