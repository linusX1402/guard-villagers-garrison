package io.github.linusx1402.garrison.worldgen;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.slf4j.Logger;

/**
 * Opens the armoury floor above a cellar. The cellar is an optional jigsaw child of the armoury, and a jigsaw block turns
 * into the same block whether or not its child exists. So the armoury alone has a closed floor with a chest on it, and
 * placing the cellar turns the floor block into a ladder and the chest into a trapdoor. Both take the direction of the
 * ladder at the cellar's connector as it stands in the world, so they are right in every rotation.
 *
 * <p>Pieces are placed parents first within a chunk, and connector, floor and hatch share one column, so the armoury's
 * part is always there already.
 */
public final class CellarHatch {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern CELLAR = Pattern.compile("village/[a-z]+/armoury_cellar");
    /** No drops and no block entity side effects: the chest's loot must not spill. */
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS
            | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;

    private CellarHatch() {}

    public static void afterPlace(Identifier template, StructureTemplateManager templates, WorldGenLevel level, BlockPos position,
            Rotation rotation, BoundingBox chunkBB) {
        if (!template.getNamespace().equals(GarrisonMod.MOD_ID) || !CELLAR.matcher(template.getPath()).matches()) return;
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation);
        for (StructureTemplate.StructureBlockInfo connector : templates.getOrEmpty(template).filterBlocks(position, settings, Blocks.JIGSAW)) {
            BlockPos pos = connector.pos();
            if (!chunkBB.isInside(pos)) continue;
            BlockState ladder = level.getBlockState(pos);
            if (!ladder.is(Blocks.LADDER)) {
                LOGGER.warn("Cellar {} at {} has no ladder at its connector, no hatch", template, position);
                continue;
            }
            Direction facing = ladder.getValue(LadderBlock.FACING);
            level.setBlock(pos.above(), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, facing), FLAGS);
            // same facing as the ladder below, which is what makes an open trapdoor climbable
            level.setBlock(pos.above(2), Blocks.JUNGLE_TRAPDOOR.defaultBlockState()
                    .setValue(TrapDoorBlock.FACING, facing).setValue(TrapDoorBlock.HALF, Half.BOTTOM), FLAGS);
        }
    }
}
