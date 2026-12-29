package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * The names a settlement has. A player's {@code custom} name wins over the {@code generated} one; empty means "none".
 * {@code given} is the name this mod last gave to a waystone of the settlement, so a later rename only touches waystones
 * that still carry it (a typed waystone name never matches).
 *
 * <p>Old worlds stored a {@code waystone} name that was shown when there was no custom name. It is read once: a
 * settlement that showed it keeps that name as its custom name, and the field is not written again.
 */
public record SettlementName(String generated, String custom, String given) {
    public static final Codec<SettlementName> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("generated").forGetter(SettlementName::generated),
            Codec.STRING.lenientOptionalFieldOf("waystone", "").forGetter(n -> ""),
            Codec.STRING.lenientOptionalFieldOf("custom", "").forGetter(SettlementName::custom),
            Codec.STRING.lenientOptionalFieldOf("given", "").forGetter(SettlementName::given))
            .apply(i, (generated, legacyWaystone, custom, given) ->
                    new SettlementName(generated, custom.isEmpty() ? legacyWaystone : custom, given)));

    public static SettlementName generated(String name) {
        return new SettlementName(name, "", "");
    }

    /** The name shown everywhere. */
    public String name() {
        return custom.isEmpty() ? generated : custom;
    }

    public NameSource source() {
        return custom.isEmpty() ? NameSource.GENERATED : NameSource.CUSTOM;
    }

    public SettlementName withCustom(String name) {
        return new SettlementName(generated, name, given);
    }

    public SettlementName withGiven(String name) {
        return new SettlementName(generated, custom, name);
    }
}
