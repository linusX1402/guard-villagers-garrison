package io.github.linusx1402.garrison.mixin.worldgen;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.linusx1402.garrison.worldgen.GarrisonQuota;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.apache.commons.lang3.mutable.MutableObject;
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
 *
 * <p>Slopes: a building's height comes from the terrain at its entrance, while the street's box starts at the terrain
 * height of the street's start. On real terrain (one block downhill is enough) the building then did not fit the box
 * and the street stayed empty. So when a garrison street is about to be placed, the terrain under it is checked
 * ({@link GarrisonQuota#streetLotFits}) and the space just below and above its box is reserved for its building; a
 * street on a cliff or with something already in that space is refused, and vanilla tries its next candidate instead.
 * If it is free, some more depth is reserved for a cellar, which as the building's child has to fit that space too.
 */
@Mixin(targets = "net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement$Placer")
public abstract class JigsawPlacerMixin {
    @Shadow
    @Final
    private List<? super PoolElementStructurePiece> pieces;

    @Shadow
    @Final
    private int maxDepth;

    @Shadow
    @Final
    private ChunkGenerator chunkGenerator;

    @Unique
    private GarrisonQuota.Village garrison$village;

    /** Space reserved for the building of each placed garrison street, beyond the street's own box. */
    @Unique
    private final Map<PoolElementStructurePiece, VoxelShape> garrison$room = new IdentityHashMap<>();

    /** The box and reserved space of the garrison street that just passed the free-space check, until it is added. */
    @Unique
    private BoundingBox garrison$pendingBox;

    @Unique
    private VoxelShape garrison$pendingRoom;

    /**
     * Vanilla's free-space check for a candidate piece. For a garrison street it also checks the terrain under the
     * street and that the space below and above its box is still free; otherwise the street counts as not fitting.
     */
    @WrapOperation(method = "tryPlacingChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/shapes/Shapes;joinIsNotEmpty(Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/VoxelShape;Lnet/minecraft/world/phys/shapes/BooleanOp;)Z"))
    private boolean garrison$checkStreetLot(VoxelShape free, VoxelShape candidate, BooleanOp op, Operation<Boolean> original,
            @Local(ordinal = 1) StructurePoolElement targetElement, @Local(argsOnly = true) LevelHeightAccessor heightAccessor,
            @Local(argsOnly = true) RandomState randomState) {
        boolean collides = original.call(free, candidate, op);
        if (collides || GarrisonQuota.classify(VillagePieces.templateId(targetElement)).kind() != GarrisonQuota.Kind.STREET) return collides;
        // the candidate is the street's box deflated by 0.25
        AABB b = candidate.bounds();
        BoundingBox box = new BoundingBox((int) Math.floor(b.minX), (int) Math.floor(b.minY), (int) Math.floor(b.minZ),
                (int) Math.ceil(b.maxX) - 1, (int) Math.ceil(b.maxY) - 1, (int) Math.ceil(b.maxZ) - 1);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = box.minX(); x <= box.maxX() + 2; x += 3) {
            for (int z = box.minZ(); z <= box.maxZ() + 2; z += 3) {
                int h = chunkGenerator.getFirstFreeHeight(Math.min(x, box.maxX()), Math.min(z, box.maxZ()), Heightmap.Types.WORLD_SURFACE_WG,
                        heightAccessor, randomState);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
        }
        if (!GarrisonQuota.streetLotFits(box.minY(), lo, hi)) {
            GarrisonQuota.streetRefused();
            return true;
        }
        AABB below = new AABB(box.minX(), Math.min(box.minY(), lo - 2), box.minZ(), box.maxX() + 1, box.minY(), box.maxZ() + 1);
        if (below.getYsize() > 0 && original.call(free, Shapes.create(below.deflate(0.25)), BooleanOp.ONLY_SECOND)) {
            GarrisonQuota.streetRefused();
            return true;
        }
        AABB deep = new AABB(box.minX(), Math.min(box.minY(), lo - 2) - GarrisonQuota.CELLAR_ROOM, box.minZ(), box.maxX() + 1, box.minY(), box.maxZ() + 1);
        // room for a cellar is optional: without it the street and its building still stand
        if (!original.call(free, Shapes.create(deep.deflate(0.25)), BooleanOp.ONLY_SECOND)) below = deep;
        AABB above = new AABB(box.minX(), box.maxY() + 1, box.minZ(), box.maxX() + 1, box.maxY() + 1 + GarrisonQuota.STREET_ROOM_UP, box.maxZ() + 1);
        VoxelShape room = below.getYsize() > 0 ? Shapes.create(below) : Shapes.empty();
        room = Shapes.joinUnoptimized(room, Shapes.joinUnoptimized(Shapes.create(above), free, BooleanOp.AND), BooleanOp.OR);
        garrison$pendingBox = box;
        garrison$pendingRoom = room;
        return false;
    }

    /** A garrison street being added takes its reserved space out of the village's free space and keeps it for its building. */
    @WrapOperation(method = "tryPlacingChildren", at = @At(value = "INVOKE", target = "Ljava/util/List;add(Ljava/lang/Object;)Z"))
    private boolean garrison$reserveStreetRoom(List<Object> list, Object piece, Operation<Boolean> original,
            @Local(argsOnly = true) MutableObject<VoxelShape> contextFree) {
        if (piece instanceof PoolElementStructurePiece street && garrison$pendingBox != null && street.getBoundingBox().equals(garrison$pendingBox)
                && GarrisonQuota.classify(VillagePieces.templateId(street.getElement())).kind() == GarrisonQuota.Kind.STREET) {
            garrison$room.put(street, garrison$pendingRoom);
            contextFree.setValue(Shapes.joinUnoptimized(contextFree.getValue(), garrison$pendingRoom, BooleanOp.ONLY_FIRST));
        }
        garrison$pendingBox = null;
        garrison$pendingRoom = null;
        return original.call(list, piece);
    }

    /** The space a garrison street offers its building: its own box plus the space reserved when it was placed. */
    @WrapOperation(method = "tryPlacingChildren", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/world/phys/shapes/Shapes;create(Lnet/minecraft/world/phys/AABB;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape garrison$streetRoom(AABB box, Operation<VoxelShape> original, @Local(argsOnly = true) PoolElementStructurePiece sourcePiece) {
        VoxelShape own = original.call(box);
        VoxelShape room = garrison$room.get(sourcePiece);
        return room == null ? own : Shapes.joinUnoptimized(own, room, BooleanOp.OR);
    }

    @WrapOperation(method = "tryPlacingChildren", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/pools/StructureTemplatePool;getShuffledTemplates(Lnet/minecraft/util/RandomSource;)Ljava/util/List;"))
    private List<StructurePoolElement> garrison$limitGarrison(StructureTemplatePool pool, RandomSource random,
            Operation<List<StructurePoolElement>> original, @Local(argsOnly = true) PoolElementStructurePiece sourcePiece,
            @Local(argsOnly = true) int depth) {
        List<StructurePoolElement> shuffled = original.call(pool, random);
        return GarrisonQuota.filter(shuffled, VillagePieces::templateId, () -> garrison$placed(sourcePiece, depth),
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
        boolean sourceIsStreet = GarrisonQuota.classify(VillagePieces.templateId(source.getElement())).kind() == GarrisonQuota.Kind.STREET;
        BoundingBox street = source.getBoundingBox();
        Set<String> types = new HashSet<>();
        int streets = 0;
        boolean sourceHasBuilding = false;
        for (Object piece : pieces) {
            if (!(piece instanceof PoolElementStructurePiece pooled)) continue;
            GarrisonQuota.Classified c = GarrisonQuota.classify(VillagePieces.templateId(pooled.getElement()));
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
}
