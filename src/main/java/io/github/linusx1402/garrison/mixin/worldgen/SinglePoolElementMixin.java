package io.github.linusx1402.garrison.mixin.worldgen;

import com.mojang.datafixers.util.Either;
import io.github.linusx1402.garrison.worldgen.ArmouryVillagers;
import io.github.linusx1402.garrison.worldgen.BuildingPlants;
import io.github.linusx1402.garrison.worldgen.CellarHatch;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import io.github.linusx1402.garrison.worldgen.StableSpawns;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Why: guards are spawned while a village piece is placed, once per chunk the piece touches (vanilla places a piece
 * chunk by chunk with {@code chunkBB} as the write box). Vanilla's own data marker hook ({@code handleDataMarker}) never
 * fires for template pieces in 26.4, because the structure block ignore processor drops the markers before they are
 * handed over, so the markers are read here as well. The one-block spawn pieces of the village stable have no marker at
 * all: {@link StableSpawns} picks them by template id. {@code LegacySinglePoolElement} inherits this method.
 */
@Mixin(SinglePoolElement.class)
public abstract class SinglePoolElementMixin {
    @Shadow
    @Final
    protected Either<Identifier, StructureTemplate> template;

    @Inject(method = "place", at = @At("RETURN"))
    private void garrison$spawnGuards(StructureTemplateManager templates, WorldGenLevel level, StructureManager structures,
            ChunkGenerator generator, BlockPos position, BlockPos referencePos, Rotation rotation, BoundingBox chunkBB,
            RandomSource random, LiquidSettings liquidSettings, boolean keepJigsaws, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) return;
        Identifier id = template.left().orElse(null);
        if (id == null) return;
        GuardSpawns.afterPlace((SinglePoolElement) (Object) this, id, templates, level, position, rotation, chunkBB);
        ArmouryVillagers.afterPlace((SinglePoolElement) (Object) this, id, templates, level, position, rotation, chunkBB);
        StableSpawns.afterPlace((SinglePoolElement) (Object) this, id, templates, level, position, rotation, chunkBB);
        CellarHatch.afterPlace(id, templates, level, position, rotation, chunkBB);
        BuildingPlants.afterPlace(id, templates, level, position, rotation, chunkBB);
    }
}
