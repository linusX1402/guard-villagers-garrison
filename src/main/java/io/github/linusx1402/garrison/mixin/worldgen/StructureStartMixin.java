package io.github.linusx1402.garrison.mixin.worldgen;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.linusx1402.garrison.worldgen.HorsePens;
import io.github.linusx1402.garrison.worldgen.PieceContext;
import java.util.List;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Why: choosing which horse pen of a village gets a mounted guard needs the whole piece list, but pieces are placed
 * one by one without seeing each other. This publishes the list in {@link PieceContext} while the structure is placed.
 *
 * <p>Cheap for every other structure: the list is only converted and published if it holds a vanilla horse piece.
 */
@Mixin(StructureStart.class)
public abstract class StructureStartMixin {
    @WrapMethod(method = "placeInChunk")
    private void garrison$publishPieces(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
            RandomSource random, BoundingBox chunkBB, ChunkPos chunkPos, Operation<Void> original) {
        List<StructurePiece> pieces = ((StructureStart) (Object) this).getPieces();
        if (!HorsePens.hasHorsePiece(pieces)) {
            original.call(level, structureManager, generator, random, chunkBB, chunkPos);
            return;
        }
        PieceContext.enter(HorsePens.refs(pieces));
        try {
            original.call(level, structureManager, generator, random, chunkBB, chunkPos);
        } finally {
            PieceContext.exit();
        }
    }
}
