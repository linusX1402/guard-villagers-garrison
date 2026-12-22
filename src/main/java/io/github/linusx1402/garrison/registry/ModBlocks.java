package io.github.linusx1402.garrison.registry;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(GarrisonMod.MOD_ID);

    public static final DeferredBlock<GarrisonBoardBlock> GARRISON_BOARD = BLOCKS.registerBlock(
            "garrison_board",
            GarrisonBoardBlock::new,
            p -> p.mapColor(MapColor.WOOD).strength(2.5F).sound(BlockSoundSets.WOOD).noOcclusion());

    private ModBlocks() {}
}
