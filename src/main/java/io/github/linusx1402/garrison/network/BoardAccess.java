package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.model.Settlement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The server-side proof that a player really stands at a board. The position comes from the client, but
 * everything else (the block, the settlement) is read here, so a forged position gains nothing.
 */
record BoardAccess(@Nullable ServerLevel level, @Nullable Settlement settlement, @Nullable Component refusal) {
    static BoardAccess resolve(ServerPlayer player, BlockPos pos) {
        if (!(player.level() instanceof ServerLevel level)) return refused("no_board");
        if (!level.isInWorldBounds(pos)) return refused("no_board");
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > NetLimits.BOARD_REACH * NetLimits.BOARD_REACH) return refused("too_far");
        // Not loaded means no block to read; reading it would load the chunk.
        if (!level.isLoaded(pos) || !(level.getBlockState(pos).getBlock() instanceof GarrisonBoardBlock)) return refused("no_board");
        return new BoardAccess(level, GarrisonBoardBlock.resolveSettlement(level, pos), null);
    }

    static BoardAccess refused(String key) {
        return new BoardAccess(null, null, ServerHandlers.reason(key));
    }
}
