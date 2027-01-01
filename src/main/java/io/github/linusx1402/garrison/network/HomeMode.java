package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardRole;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * How a guard that idles at home roams. Append-only: the codec uses the ordinal.
 * NONE: no home to speak of (another duty, or no home yet). CIRCLE: around a home somebody set. SETTLEMENT: all claimed
 * chunks of its settlement (the automatic home, the settlement centre).
 */
public enum HomeMode {
    NONE, CIRCLE, SETTLEMENT;

    public static final StreamCodec<ByteBuf, HomeMode> STREAM_CODEC = ByteBufCodecs.enumCodec(HomeMode.class, HomeMode::ordinal);

    /** {@code centre}: the centre of the member settlement, empty for a guard without one. Same rule as {@code DutyZone.isAutomaticHome}. */
    public static HomeMode of(GuardRole role, Optional<GlobalPos> home, Optional<GlobalPos> centre) {
        if (role != GuardRole.HOME || home.isEmpty()) return NONE;
        return centre.isPresent() && centre.get().equals(home.get()) ? SETTLEMENT : CIRCLE;
    }

    /** The "Roam settlement" order makes sense: a member that idles around a home somebody set. */
    public static boolean mayRoam(GuardRole role, Optional<GlobalPos> home, Optional<GlobalPos> centre) {
        return centre.isPresent() && of(role, home, centre) == CIRCLE;
    }
}
