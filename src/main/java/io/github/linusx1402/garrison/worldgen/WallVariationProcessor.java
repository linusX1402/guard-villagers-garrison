package io.github.linusx1402.garrison.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Swaps a drawn number of the visible {@code base} blocks of a closed room (the armoury cellar) for other blocks.
 * <ul>
 *   <li>{@code stairs}: only wall blocks with air beside them, so never the roof, the corners or the wall a ladder or a
 *       barrel is on. The open side faces the room, the half is random;</li>
 *   <li>{@code blocks}: any other base block that can be seen from inside, the roof included.</li>
 * </ul>
 * The choice needs the whole piece, not one chunk of it, hence {@link #evaluatesEntirePieceState()}. It is seeded from
 * the world seed and the piece position, so every chunk call that places a part of the piece agrees on it. Positions and
 * states are the template's own here: vanilla rotates the states afterwards.
 */
public record WallVariationProcessor(Block base, Swap stairs, List<Swap> blocks) implements StructureProcessor {
    /** A replacement block and how many of it one piece gets (both ends included). */
    public record Swap(Block block, int min, int max) {
        static final Codec<Swap> CODEC = RecordCodecBuilder.create(i -> i.group(
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("block").forGetter(Swap::block),
                Codec.intRange(0, 4096).fieldOf("min").forGetter(Swap::min),
                Codec.intRange(0, 4096).fieldOf("max").forGetter(Swap::max)).apply(i, Swap::new));

        int draw(SplittableRandom random) {
            return max <= min ? min : random.nextInt(min, max + 1);
        }
    }

    public static final MapCodec<WallVariationProcessor> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            BuiltInRegistries.BLOCK.byNameCodec().fieldOf("base").forGetter(WallVariationProcessor::base),
            Swap.CODEC.fieldOf("stairs").forGetter(WallVariationProcessor::stairs),
            Swap.CODEC.listOf().fieldOf("blocks").forGetter(WallVariationProcessor::blocks)).apply(i, WallVariationProcessor::new));

    private static final long SALT = 0x7761_6c6cL;

    @Override
    public MapCodec<WallVariationProcessor> codec() {
        return CODEC;
    }

    @Override
    public boolean evaluatesEntirePieceState() {
        return true;
    }

    @Override
    public List<StructureTemplate.StructureBlockInfo> finalizeProcessing(ServerLevelAccessor level, BlockPos position, BlockPos referencePos,
            List<StructureTemplate.StructureBlockInfo> original, List<StructureTemplate.StructureBlockInfo> processed,
            StructurePlaceSettings settings) {
        if (processed.isEmpty() || original.size() != processed.size()) return processed;
        Map<BlockPos, BlockState> room = new HashMap<>();
        for (int i = 0; i < processed.size(); i++) room.put(original.get(i).pos(), processed.get(i).state());

        Map<Integer, Direction> walls = new HashMap<>(); // index -> side that is open to the room
        List<Integer> wallOrder = new ArrayList<>(), visible = new ArrayList<>();
        for (int i = 0; i < processed.size(); i++) {
            if (!processed.get(i).state().is(base)) continue;
            BlockPos pos = original.get(i).pos();
            boolean seen = false;
            for (Direction side : Direction.values()) {
                BlockState beside = room.get(pos.relative(side));
                if (beside == null || beside.canOcclude() && beside.isSolidRender()) continue;
                seen = true;
                if (side.getAxis().isHorizontal() && beside.isAir() && walls.put(i, side) == null) wallOrder.add(i);
            }
            if (seen) visible.add(i);
        }

        long worldSeed = level instanceof WorldGenLevel w ? w.getSeed() : 0L;
        SplittableRandom random = new SplittableRandom(BuildingDecor.mix(worldSeed, position.asLong(), SALT));
        List<StructureTemplate.StructureBlockInfo> out = new ArrayList<>(processed);
        for (int n = stairs.draw(random); n > 0 && !wallOrder.isEmpty(); n--) {
            Integer i = wallOrder.remove(random.nextInt(wallOrder.size()));
            visible.remove(i);
            // a stair's facing is its high side, so the open side looks into the room
            swap(out, i, stairs.block().defaultBlockState()
                    .setValue(StairBlock.FACING, walls.get(i).getOpposite())
                    .setValue(StairBlock.HALF, random.nextBoolean() ? Half.TOP : Half.BOTTOM));
        }
        for (Swap swap : blocks) {
            for (int n = swap.draw(random); n > 0 && !visible.isEmpty(); n--)
                swap(out, visible.remove(random.nextInt(visible.size())), swap.block().defaultBlockState());
        }
        return out;
    }

    private static void swap(List<StructureTemplate.StructureBlockInfo> out, int i, BlockState state) {
        out.set(i, new StructureTemplate.StructureBlockInfo(out.get(i).pos(), state, null));
    }
}
