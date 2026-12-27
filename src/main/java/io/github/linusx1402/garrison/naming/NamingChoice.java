package io.github.linusx1402.garrison.naming;

import java.util.Optional;

/** Pure rule for which style names a guard: its settlement's, else the biome where it stands. */
public final class NamingChoice {
    private NamingChoice() {}

    public static NameStyle styleFor(Optional<NameStyle> settlementStyle, NameStyle biomeStyle) {
        return settlementStyle.orElse(biomeStyle);
    }
}
