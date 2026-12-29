package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.block.BoardResolution;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.rules.SettlementRule;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The server-side proof that a player really stands at a board. The position comes from the client, but
 * everything else (the block, the settlement) is read here, so a forged position gains nothing.
 *
 * @param prompt set when the board is unanswered (refusal {@code board_unbound}): a {@code Padding} (join only) or an {@code Unbound} (found) question
 */
record BoardAccess(@Nullable ServerLevel level, @Nullable Settlement settlement, @Nullable Component refusal,
                   @Nullable BoardResolution prompt) {
    /**
     * @param mayFound true only on player-driven paths (using the board, board actions other than Refresh): they may
     *                 found or register a settlement; everything else only reads (DECISIONS.md, Settlements)
     */
    static BoardAccess resolve(ServerPlayer player, BlockPos pos, boolean mayFound) {
        String problem = problem(player, pos);
        if (problem != null) return refused(problem);
        ServerLevel level = (ServerLevel) player.level();
        return switch (GarrisonBoardBlock.resolve(level, pos, mayFound)) {
            case BoardResolution.Bound b -> SettlementRule.blacklisted(GarrisonData.get(level.getServer()).access(b.settlement().id()), player.getUUID())
                    ? refused("blacklisted") : new BoardAccess(level, b.settlement(), null, null);
            case BoardResolution.Padding p -> new BoardAccess(level, null, ServerHandlers.reason("board_unbound"), p);
            case BoardResolution.Unbound u -> mayFound ? new BoardAccess(level, null, ServerHandlers.reason("board_unbound"), u) : refused("board_unbound");
        };
    }

    /**
     * Null when a loaded board stands at {@code pos} in the player's level within board reach, else the refusal key
     * ({@code no_board} or {@code too_far}).
     */
    static @Nullable String problem(ServerPlayer player, BlockPos pos) {
        if (!(player.level() instanceof ServerLevel level)) return "no_board";
        if (!level.isInWorldBounds(pos)) return "no_board";
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > NetLimits.BOARD_REACH * NetLimits.BOARD_REACH) return "too_far";
        // Not loaded means no block to read; reading it would load the chunk.
        if (!level.isLoaded(pos) || !(level.getBlockState(pos).getBlock() instanceof GarrisonBoardBlock)) return "no_board";
        return null;
    }

    static BoardAccess refused(String key) {
        return new BoardAccess(null, null, ServerHandlers.reason(key), null);
    }
}
