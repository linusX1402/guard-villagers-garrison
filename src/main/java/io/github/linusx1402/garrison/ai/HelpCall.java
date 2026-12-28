package io.github.linusx1402.garrison.ai;

import net.minecraft.core.BlockPos;

import java.util.UUID;

/**
 * A guard's call to help against a threat. {@code pos} is where the threat was when the call was made (the trip re-aims at
 * its current position); {@code until} is the game time at which the call ends.
 */
public record HelpCall(UUID threat, BlockPos pos, long until) {}
