package io.github.linusx1402.garrison.mixin.worldgen;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.linusx1402.garrison.worldgen.HorsePens;
import io.github.linusx1402.garrison.worldgen.VillageMountedGuards;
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
 * Why: a mounted guard needs the whole piece list of a village (to choose a horse pen) and all pieces of the chunk in
 * place (so that none buries it). Pieces are placed one by one without seeing each other, so this runs after them.
 *
 * <p>Cheap for every other structure: the list is only converted if it holds a vanilla horse or camel piece.
 */
@Mixin(StructureStart.class)
public abstract class StructureStartMixin {
    @WrapMethod(method = "placeInChunk")
    private void garrison$mountedGuards(WorldGenLevel level, StructureManager structureManager, ChunkGenerator generator,
            RandomSource random, BoundingBox chunkBB, ChunkPos chunkPos, Operation<Void> original) {
        original.call(level, structureManager, generator, random, chunkBB, chunkPos);
        List<StructurePiece> pieces = ((StructureStart) (Object) this).getPieces();
        if (HorsePens.hasMountPiece(pieces)) VillageMountedGuards.afterStructure(() -> HorsePens.refs(pieces), level, chunkBB);
    }
}
