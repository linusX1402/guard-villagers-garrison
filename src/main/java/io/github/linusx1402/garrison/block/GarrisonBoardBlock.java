package io.github.linusx1402.garrison.block;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.settlement.SettlementDetector;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

public class GarrisonBoardBlock extends HorizontalDirectionalBlock {
    /** Desk body plus the book stack and inkwell on top, modelled facing north and turned with the block. */
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
            Block.box(0, 0, 0, 16, 12, 16),
            Block.box(9.5, 12, 8, 14.5, 16, 15),
            Block.box(1.5, 12, 6, 4.5, 14.5, 9)));

    public GarrisonBoardBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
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
        resolveSettlement(level, pos);
    }

    /**
     * The settlement a board belongs to, always derived from its position on the server. The detector returns a
     * known settlement or registers a village not seen before, so a board inside a village never makes a second one.
     */
    public static Settlement resolveSettlement(ServerLevel level, BlockPos pos) {
        return SettlementDetector.findOrRegisterFresh(level, pos)
                .orElseGet(() -> {
                    Settlement created = GarrisonData.get(level.getServer()).registerSettlement(SettlementKind.BOARD, level.dimension(), pos);
                    SettlementDetector.invalidateNoVillage(level.dimension(), pos);
                    return created;
                });
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        openBoard((ServerPlayer) player, pos);
        return InteractionResult.SUCCESS_SERVER;
    }

    /** Sends the board snapshot after the server-side checks; the client opens its screen when it arrives. */
    public static void openBoard(ServerPlayer player, BlockPos pos) {
        ServerHandlers.openBoard(player, pos);
    }
}
