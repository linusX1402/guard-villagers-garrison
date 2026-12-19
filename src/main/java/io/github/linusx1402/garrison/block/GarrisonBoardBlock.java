package io.github.linusx1402.garrison.block;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.SettlementKind;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

public class GarrisonBoardBlock extends HorizontalDirectionalBlock {
    public GarrisonBoardBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level instanceof ServerLevel serverLevel) {
            registerBoardSettlement(serverLevel, pos);
        }
    }

    /** Joins the settlement covering the board, or founds a BOARD settlement. Breaking the board deletes nothing. */
    private static void registerBoardSettlement(ServerLevel level, BlockPos pos) {
        GarrisonData data = GarrisonData.get(level.getServer());
        // Village detection may not have run yet, so ask it first; falls back to a BOARD settlement.
        Optional<BlockPos> village = findVillageCenterNear(level, pos);
        if (village.isPresent()) {
            data.registerSettlement(SettlementKind.VILLAGE, level.dimension(), village.get());
        }
        data.registerSettlement(SettlementKind.BOARD, level.dimension(), pos);
    }

    /**
     * Call site for SettlementDetector (S04): return the bell or centre of a vanilla village near {@code pos}.
     * Empty until the detector is merged.
     */
    private static Optional<BlockPos> findVillageCenterNear(ServerLevel level, BlockPos pos) {
        return Optional.empty();
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        openBoard((ServerPlayer) player, pos);
        return InteractionResult.SUCCESS_SERVER;
    }

    /** Server-side hook for the Garrison Board screen (S08 opens it here). */
    public static void openBoard(ServerPlayer player, BlockPos pos) {
    }
}
