package io.github.linusx1402.garrison.block;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.settlement.SettlementDetector;
import io.github.linusx1402.garrison.settlement.SettlementNaming;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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
            // Placement may found or register; a PROMPT asks the player who placed it, or nobody (and does nothing).
            BoardResolution resolution = resolve(serverLevel, pos, true);
            if (resolution instanceof BoardResolution.Prompt prompt && by instanceof ServerPlayer player) {
                ServerHandlers.sendPrompt(player, pos, prompt);
            }
        }
    }

    /** Breaking (or any removal of) a board drops its binding; the settlement and everything in it stay (spec 2.4). */
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
        GarrisonData.get(level.getServer()).unbind(level.dimension(), pos);
    }

    /**
     * The one board resolver (DECISIONS.md, Settlements), checked in this order:
     * <ol>
     *   <li>a saved binding of this position whose settlement still exists;</li>
     *   <li>the settlement covering the board ({@code settlementRadius}, boundary inside);</li>
     *   <li>village detection, only a village whose centre covers the board ({@code mayFound} only);</li>
     *   <li>the nearest settlement whose centre is more than the radius and at most twice the radius away: PROMPT with it;</li>
     *   <li>otherwise PROMPT without a candidate ({@code mayFound} only), else UNBOUND. Founding never happens here.</li>
     * </ol>
     * Only player-driven paths (placement, using the block, the prompt answer, board actions other than Refresh) pass
     * {@code mayFound = true}; refreshes, live-view pushes and guard actions never create or register anything.
     */
    public static BoardResolution resolve(ServerLevel level, BlockPos pos, boolean mayFound) {
        GarrisonData data = GarrisonData.get(level.getServer());
        var dimension = level.dimension();
        Optional<UUID> bound = data.binding(dimension, pos);
        if (bound.isPresent()) {
            Optional<Settlement> settlement = data.settlement(bound.get());
            // Lazy prune: the board went without the removal hook (e.g. replaced without neighbour updates).
            boolean boardGone = level.isLoaded(pos) && !(level.getBlockState(pos).getBlock() instanceof GarrisonBoardBlock);
            if (settlement.isPresent() && !boardGone) return new BoardResolution.Bound(settlement.get());
            data.unbind(dimension, pos);
        }
        int radius = GarrisonConfig.SETTLEMENT_RADIUS.get();
        Optional<Settlement> covering = data.settlementAt(dimension, pos, radius);
        if (covering.isPresent()) return new BoardResolution.Bound(covering.get());
        if (mayFound) {
            Optional<Settlement> village = SettlementDetector.findOrRegisterFresh(level, pos);
            if (village.isPresent()) return new BoardResolution.Bound(village.get());
        }
        // Nothing within the radius, so the nearest within twice the radius lies in the ring.
        Optional<Settlement> candidate = data.settlementAt(dimension, pos, 2 * radius);
        if (candidate.isPresent()) {
            return new BoardResolution.Prompt(candidate, (int) Math.round(candidate.get().horizontalDistance(pos)));
        }
        if (!mayFound) return new BoardResolution.Unbound();
        // A desk never founds by itself: the player answers with a name (prompt answer "found").
        return new BoardResolution.Prompt(Optional.empty(), 0);
    }

    /**
     * Registers an unowned BOARD settlement centred on the board. It may overlap a neighbour's radius. Callers that act for
     * a player go through {@code SettlementService.found}, which checks rank, limit and name and sets the owner.
     */
    public static Settlement found(ServerLevel level, BlockPos pos) {
        Settlement created = GarrisonData.get(level.getServer())
                .registerSettlement(SettlementKind.BOARD, level.dimension(), pos, GarrisonConfig.SETTLEMENT_RADIUS.get());
        SettlementNaming.refresh(level.getServer(), created);
        SettlementDetector.invalidateNoVillage(level.dimension(), pos);
        return created;
    }

    /**
     * For tests: the board's settlement; an unowned one is founded when nothing is nearby.
     *
     * @throws IllegalStateException when the board would ask the player to choose (PROMPT with a candidate)
     */
    public static Settlement resolveSettlement(ServerLevel level, BlockPos pos) {
        BoardResolution resolution = resolve(level, pos, true);
        if (resolution instanceof BoardResolution.Bound bound) return bound.settlement();
        if (resolution instanceof BoardResolution.Prompt prompt && prompt.candidate().isEmpty()) return found(level, pos);
        throw new IllegalStateException("board at " + pos + " needs an answer: " + resolution);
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
