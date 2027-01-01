package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.LandGeometry.Edge;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;

/**
 * The claim border drawn on the ground while the orders scroll is held (pure: no world access, the terrain comes in as
 * a {@link PreviewBuilder.Ground}). Each chunk side that faces unclaimed land becomes a low, clear wall in the claim
 * colour (a base line, a top line and a faint fill); the outer edge of the one-chunk padding band becomes a flat,
 * dimmer line on the ground. Only edges within {@link #RANGE} blocks of the player are drawn, at most
 * {@link #MAX_EDGES} of them, the nearest first. Built once per frame/chunk change by {@link PreviewScenes}.
 */
final class LandBorderScene {
    /** Edges farther than this from the player (nearest point of the edge) are not drawn. */
    static final double RANGE = 48;
    /** Chunk sides drawn at most (claim and padding together). */
    static final int MAX_EDGES = 512;
    /** Wall height above the ground; low so it neither hides the area previews nor the view. */
    static final double WALL = 3;
    /** Length of one terrain-following piece along an edge. */
    static final int PIECE = 2;
    /** Line lift over the block faces. */
    static final double LIFT = 0.05;

    /** Claim border: gold line, very faint fill. Padding: the same hue, dimmer, line only. */
    static final int CLAIM = 0xFFF2C94C;
    static final int CLAIM_FILL = 0x1CF2C94C;
    static final int PADDING = 0x80C9A23C;

    /** The scene, and whether all the ground it stands on was known (false: some piece used the fallback height). */
    record Built(Scene scene, boolean complete) {}

    /** One chosen chunk side with its distance to the player. */
    record Chosen(Edge edge, boolean padding, double distance) {}

    private LandBorderScene() {}

    /**
     * The edges to draw: claim sides and outer padding sides within {@link #RANGE}, nearest first (claim before
     * padding on equal distance), cut to {@link #MAX_EDGES}. Empty for a landless claim.
     */
    static List<Chosen> choose(Set<ChunkPos> claim, double px, double pz) {
        return choose(claim, px, pz, MAX_EDGES);
    }

    /** As {@link #choose(Set, double, double)} with an explicit cap (the real one is hard to reach within the range). */
    static List<Chosen> choose(Set<ChunkPos> claim, double px, double pz, int cap) {
        List<Chosen> all = new ArrayList<>();
        if (claim.isEmpty()) return all;
        for (Edge e : LandGeometry.outline(claim)) add(all, e, false, px, pz);
        for (Edge e : LandGeometry.outline(LandGeometry.dilate(claim))) add(all, e, true, px, pz);
        all.sort(Comparator.comparingDouble(Chosen::distance).thenComparing(Chosen::padding));
        return all.size() > cap ? new ArrayList<>(all.subList(0, cap)) : all;
    }

    private static void add(List<Chosen> out, Edge e, boolean padding, double px, double pz) {
        double d = distance(e, px, pz);
        if (d <= RANGE) out.add(new Chosen(e, padding, d));
    }

    /** Distance from (px, pz) to the nearest point of the edge's 16-block segment. */
    static double distance(Edge e, double px, double pz) {
        double x0 = e.chunk().x() * 16.0;
        double z0 = e.chunk().z() * 16.0;
        double ax = x0 + (e.side() == LandGeometry.Side.EAST ? 16 : 0);
        double az = z0 + (e.side() == LandGeometry.Side.SOUTH ? 16 : 0);
        double bx = e.side().dx != 0 ? ax : ax + 16;
        double bz = e.side().dx != 0 ? az + 16 : az;
        double cx = Math.max(Math.min(ax, bx), Math.min(px, Math.max(ax, bx)));
        double cz = Math.max(Math.min(az, bz), Math.min(pz, Math.max(az, bz)));
        return Math.hypot(px - cx, pz - cz);
    }

    /** The border scene for a claim; {@code fallback} is the height where the ground is unknown (the player's feet). */
    static Built build(Set<ChunkPos> claim, double px, double pz, PreviewBuilder.Ground ground, double fallback) {
        Scene scene = new Scene();
        boolean complete = true;
        for (Chosen c : choose(claim, px, pz)) {
            complete &= piece(scene, c, ground, fallback);
        }
        return new Built(scene, complete);
    }

    /** One edge as terrain-following pieces; false when some piece had to use the fallback height. */
    private static boolean piece(Scene scene, Chosen c, PreviewBuilder.Ground ground, double fallback) {
        Edge e = c.edge();
        int x0 = e.chunk().x() * 16;
        int z0 = e.chunk().z() * 16;
        boolean alongX = e.side().dx == 0;
        // The line sits on the boundary between the chunk and its neighbour; the column sampled is the one inside the chunk.
        int fixed = alongX ? (e.side() == LandGeometry.Side.SOUTH ? z0 + 16 : z0) : (e.side() == LandGeometry.Side.EAST ? x0 + 16 : x0);
        int inner = alongX ? (e.side() == LandGeometry.Side.SOUTH ? z0 + 15 : z0) : (e.side() == LandGeometry.Side.EAST ? x0 + 15 : x0);
        int start = alongX ? x0 : z0;
        boolean known = true;
        for (int t = 0; t < 16; t += PIECE) {
            int sx = alongX ? start + t : inner;
            int sz = alongX ? inner : start + t;
            double h = ground.at(sx, sz);
            if (Double.isNaN(h)) {
                h = fallback;
                known = false;
            }
            double a = start + t;
            double b = start + t + PIECE;
            double y = h + LIFT;
            if (c.padding()) {
                line(scene, alongX, fixed, a, b, y, PADDING);
            } else {
                line(scene, alongX, fixed, a, b, y, CLAIM);
                line(scene, alongX, fixed, a, b, y + WALL, CLAIM);
                if (alongX) scene.quad(CLAIM_FILL, a, y, fixed, b, y, fixed, b, y + WALL, fixed, a, y + WALL, fixed);
                else scene.quad(CLAIM_FILL, fixed, y, a, fixed, y, b, fixed, y + WALL, b, fixed, y + WALL, a);
            }
        }
        return known;
    }

    private static void line(Scene scene, boolean alongX, double fixed, double a, double b, double y, int argb) {
        if (alongX) scene.line(a, y, fixed, b, y, fixed, argb);
        else scene.line(fixed, y, a, fixed, y, b, argb);
    }
}
