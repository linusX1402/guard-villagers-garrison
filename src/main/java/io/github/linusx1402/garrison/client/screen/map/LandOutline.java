package io.github.linusx1402.garrison.client.screen.map;

import io.github.linusx1402.garrison.land.LandGeometry;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import net.minecraft.world.level.ChunkPos;

/**
 * The border of a set of chunks as pixel rectangles, shared by every map that draws one. The line lies inside the chunks,
 * along their outer edges. Where the border turns inwards the two lines belong to different chunks and would leave the
 * corner open, so the chunk between them gets a square there. Pure: a map gives the pixel at which a chunk column or row
 * starts, so lines sit on whole pixels at every zoom.
 */
public final class LandOutline {
    public static final LandOutline EMPTY = new LandOutline(List.of(), List.of());

    private final List<LandGeometry.Edge> edges;
    private final List<Corner> corners;

    /** A chunk that has both neighbours towards a corner but not the chunk diagonally behind it. */
    private record Corner(ChunkPos chunk, boolean east, boolean south) {}

    /** Screen pixels, {@code x1} and {@code y1} exclusive. */
    public record Rect(int x0, int y0, int x1, int y1) {}

    private LandOutline(List<LandGeometry.Edge> edges, List<Corner> corners) {
        this.edges = edges;
        this.corners = corners;
    }

    public static LandOutline of(Set<ChunkPos> chunks) {
        if (chunks.isEmpty()) return EMPTY;
        List<Corner> corners = new ArrayList<>();
        for (ChunkPos c : chunks) {
            for (int dx = -1; dx <= 1; dx += 2) {
                for (int dz = -1; dz <= 1; dz += 2) {
                    if (chunks.contains(new ChunkPos(c.x() + dx, c.z())) && chunks.contains(new ChunkPos(c.x(), c.z() + dz))
                            && !chunks.contains(new ChunkPos(c.x() + dx, c.z() + dz))) {
                        corners.add(new Corner(c, dx > 0, dz > 0));
                    }
                }
            }
        }
        return new LandOutline(LandGeometry.outline(chunks), corners);
    }

    public boolean isEmpty() {
        return edges.isEmpty();
    }

    /**
     * The rectangles of a line {@code t} px thick.
     *
     * @param px screen x at which a chunk column starts
     * @param pz screen y at which a chunk row starts
     */
    public List<Rect> rects(IntUnaryOperator px, IntUnaryOperator pz, int t) {
        List<Rect> out = new ArrayList<>(edges.size() + corners.size());
        for (LandGeometry.Edge e : edges) {
            int x0 = px.applyAsInt(e.chunk().x());
            int x1 = px.applyAsInt(e.chunk().x() + 1);
            int y0 = pz.applyAsInt(e.chunk().z());
            int y1 = pz.applyAsInt(e.chunk().z() + 1);
            out.add(switch (e.side()) {
                case NORTH -> new Rect(x0, y0, x1, y0 + t);
                case SOUTH -> new Rect(x0, y1 - t, x1, y1);
                case WEST -> new Rect(x0, y0, x0 + t, y1);
                case EAST -> new Rect(x1 - t, y0, x1, y1);
            });
        }
        for (Corner c : corners) {
            int x = c.east ? px.applyAsInt(c.chunk.x() + 1) - t : px.applyAsInt(c.chunk.x());
            int y = c.south ? pz.applyAsInt(c.chunk.z() + 1) - t : pz.applyAsInt(c.chunk.z());
            out.add(new Rect(x, y, x + t, y + t));
        }
        return out;
    }
}
