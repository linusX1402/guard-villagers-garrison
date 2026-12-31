package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import net.minecraft.core.BlockPos;

import java.util.UUID;

/**
 * A guard's call to help against a threat. {@code pos} is where the threat was when the call was made (the trip re-aims at
 * its current position); {@code until} is the game time at which the call ends; {@code range} is how far from where the
 * helper answered the threat may get before the call ends (0: the help range of the config; a horn call carries its own).
 */
public record HelpCall(UUID threat, BlockPos pos, long until, int range) {
    public HelpCall(UUID threat, BlockPos pos, long until) {
        this(threat, pos, until, 0);
    }

    /** The range this call holds for. */
    public int reach() {
        return range > 0 ? range : GarrisonConfig.HELP_RANGE.get();
    }
}
