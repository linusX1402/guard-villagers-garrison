package io.github.linusx1402.garrison.worldgen;

import io.github.linusx1402.garrison.rules.MountKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import io.github.linusx1402.garrison.mixin.worldgen.SinglePoolElementAccessor;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;

/**
 * Finds the horse pens of a village in its whole piece list.
 *
 * <p>Why: vanilla puts horses into villages only through the pool {@code minecraft:village/common/animals}, as the
 * small templates {@code horses_1} to {@code horses_5}. "A village has a horse pen with a horse" therefore means its
 * piece list holds such a piece. The choice of which pen
 * gets a mounted guard ({@link VillageMountedGuards}) is made here, from the full list, and is the same in every chunk because the list order is
 * saved with the structure start.
 *
 * <p>Pure rules: no config and no world access, so it is unit testable. {@link #refs} is the only part that touches
 * game classes.
 */
public final class HorsePens {
    private static final Pattern HORSE_PIECE = Pattern.compile("minecraft:village/common/animals/horses_[1-5]");

    /** The vanilla desert village camel piece (pool {@code village/desert/camel}, a legacy element). */
    public static final String CAMEL_PIECE = "minecraft:village/desert/camel_spawn";

    /** The garrison stables: the building brings its own camels (desert) or horses (plains). */
    private static final String DESERT_STABLE = "guardvillagersgarrison:village/desert/stable";
    private static final Pattern GARRISON_STABLE = Pattern.compile("guardvillagersgarrison:village/(desert|plains)/stable");

    /** A pen (or free piece) that gets a mounted spawn and what is spawned there: a horse guard or a camel pair. */
    public record MountedPen(MountKind kind, BoundingBox box) {}

    /** A piece reduced to what the rules need: its template id (null if it has none) and its box. */
    public record PieceRef(String templateId, BoundingBox box) {}

    private HorsePens() {}

    /** True for the vanilla horse templates {@code horses_1} to {@code horses_5}. */
    public static boolean isHorsePiece(String templateId) {
        return templateId != null && HORSE_PIECE.matcher(templateId).matches();
    }

    /** True for the vanilla desert village camel piece. */
    public static boolean isCamelPiece(String templateId) {
        return CAMEL_PIECE.equals(templateId);
    }

    /** True if the village holds a garrison stable (plains or desert). */
    public static boolean hasGarrisonStable(List<PieceRef> pieces) {
        for (PieceRef piece : pieces) {
            if (piece.templateId() != null && GARRISON_STABLE.matcher(piece.templateId()).matches()) return true;
        }
        return false;
    }

    /**
     * The pen around a horse piece: the smallest non-horse piece whose box contains the horse piece's box. Empty if no
     * piece does (the horse piece stands free).
     */
    public static Optional<BoundingBox> penFor(List<PieceRef> pieces, BoundingBox horsePiece) {
        BoundingBox best = null;
        long bestVolume = Long.MAX_VALUE;
        for (PieceRef piece : pieces) {
            if (isHorsePiece(piece.templateId()) || isCamelPiece(piece.templateId()) || !contains(piece.box(), horsePiece)) continue;
            long volume = volume(piece.box());
            if (volume < bestVolume) {
                best = piece.box();
                bestVolume = volume;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * The pens that get a mounted guard: the pen of every horse piece in list order (a piece without a pen stands for
     * itself), each pen once, at most {@code count} of them; {@code count <= 0} gives none.
     */
    public static List<BoundingBox> pens(List<PieceRef> pieces, int count) {
        return pieces.stream()
                .filter(piece -> isHorsePiece(piece.templateId()))
                .map(piece -> penFor(pieces, piece.box()).orElse(piece.box()))
                .distinct()
                .limit(Math.max(0, count))
                .toList();
    }

    /** The number of desert garrison stables; each brings its own camel pair. */
    public static int desertStables(List<PieceRef> pieces) {
        int n = 0;
        for (PieceRef piece : pieces) {
            if (DESERT_STABLE.equals(piece.templateId())) n++;
        }
        return n;
    }

    /**
     * Every spawn of a village, at most {@code count} in all, a camel pair counting as one: the horse pens first (as
     * {@link #pens}), then the pens of the camel pieces in list order. The camel pair of every desert garrison stable (spawned from
     * its own data markers, not listed here) counts once against {@code count}, after the horse pens, if
     * {@code stablePairs} (false when stable guards stand on foot). A pen is listed once.
     */
    public static List<MountedPen> mountedPens(List<PieceRef> pieces, int count, boolean stablePairs) {
        List<MountedPen> result = new ArrayList<>();
        for (BoundingBox pen : pens(pieces, count)) result.add(new MountedPen(MountKind.HORSE, pen));
        int limit = Math.max(0, count) - (stablePairs ? desertStables(pieces) : 0);
        for (PieceRef piece : pieces) {
            if (result.size() >= limit) break;
            if (!isCamelPiece(piece.templateId())) continue;
            MountedPen pen = new MountedPen(MountKind.CAMEL, penFor(pieces, piece.box()).orElse(piece.box()));
            if (result.stream().noneMatch(p -> p.box().equals(pen.box()))) result.add(pen);
        }
        return result;
    }

    /**
     * The boxes of the village's open ground: its streets and town centres. A guard is only spawned on these, so never in
     * a house, a yard or another animal pen.
     */
    public static List<BoundingBox> openGround(List<PieceRef> pieces) {
        return pieces.stream()
                .filter(piece -> piece.templateId() != null
                        && (piece.templateId().contains("/streets/") || piece.templateId().contains("/town_centers/")))
                .map(PieceRef::box)
                .toList();
    }

    /** Zombie village pieces sit under {@code village/<style>/zombie/}; one such piece marks the whole village. */
    public static boolean zombieVillage(List<PieceRef> pieces) {
        for (PieceRef piece : pieces) {
            if (piece.templateId() != null && piece.templateId().contains("/zombie/")) return true;
        }
        return false;
    }

    /**
     * Whether any piece is a vanilla horse template. Allocation-free (no ids as strings, no list), so it is cheap enough
     * for every chunk of every structure; {@link #refs} is only worth calling when this is true.
     */
    public static boolean hasHorsePiece(List<StructurePiece> pieces) {
        for (StructurePiece piece : pieces) {
            if (!(piece instanceof PoolElementStructurePiece pooled) || !(pooled.getElement() instanceof SinglePoolElement)) continue;
            var template = ((SinglePoolElementAccessor) pooled.getElement()).garrison$template().left();
            if (template.isPresent() && "minecraft".equals(template.get().getNamespace())
                    && template.get().getPath().startsWith("village/common/animals/horses_")
                    && isHorsePiece(template.get().toString())) {
                return true;
            }
        }
        return false;
    }

    /** Whether any piece is a vanilla horse template or the desert camel piece; as cheap as {@link #hasHorsePiece}. */
    public static boolean hasMountPiece(List<StructurePiece> pieces) {
        if (hasHorsePiece(pieces)) return true;
        for (StructurePiece piece : pieces) {
            if (!(piece instanceof PoolElementStructurePiece pooled) || !(pooled.getElement() instanceof SinglePoolElement)) continue;
            var template = ((SinglePoolElementAccessor) pooled.getElement()).garrison$template().left();
            if (template.isPresent() && "minecraft".equals(template.get().getNamespace())
                    && "village/desert/camel_spawn".equals(template.get().getPath())) {
                return true;
            }
        }
        return false;
    }

    /** Converts a structure's pieces; pieces without a template id keep a null id and still count as boxes. */
    public static List<PieceRef> refs(List<StructurePiece> pieces) {
        List<PieceRef> refs = new ArrayList<>(pieces.size());
        for (StructurePiece piece : pieces) {
            String id = piece instanceof PoolElementStructurePiece pooled ? VillagePieces.templateId(pooled.getElement()) : null;
            refs.add(new PieceRef(id, piece.getBoundingBox()));
        }
        return refs;
    }

    private static boolean contains(BoundingBox outer, BoundingBox inner) {
        return outer.minX() <= inner.minX() && outer.maxX() >= inner.maxX()
                && outer.minY() <= inner.minY() && outer.maxY() >= inner.maxY()
                && outer.minZ() <= inner.minZ() && outer.maxZ() >= inner.maxZ();
    }

    private static long volume(BoundingBox box) {
        return (long) box.getXSpan() * box.getYSpan() * box.getZSpan();
    }
}
