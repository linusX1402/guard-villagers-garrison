package io.github.linusx1402.garrison.mixin.worldgen;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.linusx1402.garrison.worldgen.GarrisonQuota;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Why: a village may only have a few garrison buildings and never two of a type, and a garrison street must never be
 * left without its building. The jigsaw assembly of one village runs in one {@code Placer} on one thread, and every
 * candidate list comes from {@code getShuffledTemplates}, so that is where the garrison candidates are thinned out:
 * see {@link GarrisonQuota} for the rules.
 *
 * <p>The quota is rolled lazily on the first candidate list, from the position of the first piece (the village centre)
 * and not from the placer's random, so vanilla's random sequence is not disturbed. Lists without a garrison element come
 * back unchanged, which makes this inert for every other jigsaw structure.
 *
 * <p>A garrison street's building entrances target points inside the street's own box, so vanilla makes every building
 * of that street fit inside the street's box. "This street already has its building" is therefore a garrison building
 * whose box lies inside the street's box (x and z).
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement$Placer")
public abstract class JigsawPlacerMixin {
    @Shadow
    @Final
    private List<? super PoolElementStructurePiece> pieces;

    @Shadow
    @Final
    private int maxDepth;

    @Unique
    private GarrisonQuota.Village garrison$village;

    @WrapOperation(method = "tryPlacingChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/pools/StructureTemplatePool;getShuffledTemplates(Lnet/minecraft/util/RandomSource;)Ljava/util/List;"))
    private List<StructurePoolElement> garrison$limitGarrison(StructureTemplatePool pool, RandomSource random,
            Operation<List<StructurePoolElement>> original, @Local(argsOnly = true) PoolElementStructurePiece sourcePiece,
            @Local(argsOnly = true) int depth) {
        List<StructurePoolElement> shuffled = original.call(pool, random);
        return GarrisonQuota.filter(shuffled, JigsawPlacerMixin::garrison$idOf, () -> garrison$placed(sourcePiece, depth),
                garrison$village().quota(), garrison$village().random(), GarrisonQuota.promoteChance());
    }

    @Unique
    private GarrisonQuota.Village garrison$village() {
        if (garrison$village == null) {
            long centre = pieces.isEmpty() || !(pieces.get(0) instanceof PoolElementStructurePiece first) ? 0L : first.getPosition().asLong();
            garrison$village = new GarrisonQuota.Village(GarrisonQuota.seedFor(centre), GarrisonQuota.countWeights());
        }
        return garrison$village;
    }

    /** The garrison building types and garrison streets among the pieces placed so far, seen from {@code source}. */
    @Unique
    private GarrisonQuota.Placed garrison$placed(PoolElementStructurePiece source, int depth) {
        boolean sourceIsStreet = GarrisonQuota.classify(garrison$idOf(source.getElement())).kind() == GarrisonQuota.Kind.STREET;
        BoundingBox street = source.getBoundingBox();
        Set<String> types = new HashSet<>();
        int streets = 0;
        boolean sourceHasBuilding = false;
        for (Object piece : pieces) {
            if (!(piece instanceof PoolElementStructurePiece pooled)) continue;
            GarrisonQuota.Classified c = GarrisonQuota.classify(garrison$idOf(pooled.getElement()));
            if (c.kind() == GarrisonQuota.Kind.BUILDING) {
                types.add(c.type());
                if (sourceIsStreet && garrison$insideXZ(pooled.getBoundingBox(), street)) sourceHasBuilding = true;
            } else if (c.kind() == GarrisonQuota.Kind.STREET) {
                streets++;
            }
        }
        return new GarrisonQuota.Placed(types, streets, sourceHasBuilding, GarrisonQuota.roomForStreet(depth, maxDepth));
    }

    @Unique
    private static boolean garrison$insideXZ(BoundingBox inner, BoundingBox outer) {
        return inner.minX() >= outer.minX() && inner.maxX() <= outer.maxX() && inner.minZ() >= outer.minZ() && inner.maxZ() <= outer.maxZ();
    }

    @Unique
    private static String garrison$idOf(StructurePoolElement element) {
        if (!(element instanceof SinglePoolElement)) return null;
        return ((SinglePoolElementAccessor) element).garrison$template().left().map(Object::toString).orElse(null);
    }
}
