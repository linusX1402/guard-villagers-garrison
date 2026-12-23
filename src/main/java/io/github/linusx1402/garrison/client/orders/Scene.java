package io.github.linusx1402.garrison.client.orders;

import java.util.ArrayList;
import java.util.List;

/**
 * Geometry for one frame in world coordinates: coloured line segments and filled quads. Shapes are built from
 * edges (a box is 12 lines and 6 quads; cell sets come from {@link CellOutline}: outer edges, merged fill).
 * Plain Java, so the builders are testable without a window.
 */
public final class Scene {
    public record Line(double x1, double y1, double z1, double x2, double y2, double z2, int argb) {}

    /** Four corners, counter-clockwise or not: the fill pipeline draws both sides. */
    public record Quad(double[] c, int argb) {}

    private final List<Line> lines = new ArrayList<>();
    private final List<Quad> quads = new ArrayList<>();

    public List<Line> lines() {
        return lines;
    }

    public List<Quad> quads() {
        return quads;
    }

    public boolean isEmpty() {
        return lines.isEmpty() && quads.isEmpty();
    }

    public void line(double x1, double y1, double z1, double x2, double y2, double z2, int argb) {
        lines.add(new Line(x1, y1, z1, x2, y2, z2, argb));
    }

    public void quad(int argb, double... corners) {
        quads.add(new Quad(corners, argb));
    }

    /** Axis-aligned box between two world-space corners; either colour may be 0 to skip it. */
    public void box(double x0, double y0, double z0, double x1, double y1, double z1, int lineArgb, int fillArgb) {
        if (lineArgb != 0) {
            line(x0, y0, z0, x1, y0, z0, lineArgb); line(x0, y0, z1, x1, y0, z1, lineArgb);
            line(x0, y1, z0, x1, y1, z0, lineArgb); line(x0, y1, z1, x1, y1, z1, lineArgb);
            line(x0, y0, z0, x0, y0, z1, lineArgb); line(x1, y0, z0, x1, y0, z1, lineArgb);
            line(x0, y1, z0, x0, y1, z1, lineArgb); line(x1, y1, z0, x1, y1, z1, lineArgb);
            line(x0, y0, z0, x0, y1, z0, lineArgb); line(x1, y0, z0, x1, y1, z0, lineArgb);
            line(x0, y0, z1, x0, y1, z1, lineArgb); line(x1, y0, z1, x1, y1, z1, lineArgb);
        }
        if (fillArgb != 0) {
            quad(fillArgb, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
            quad(fillArgb, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
            quad(fillArgb, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
            quad(fillArgb, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
            quad(fillArgb, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
            quad(fillArgb, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
        }
    }
}
