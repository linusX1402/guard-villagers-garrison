package io.github.linusx1402.garrison.client.screen.map;

import io.github.linusx1402.garrison.client.screen.TerritoryColours;
import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.client.screen.widget.Swatch;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.network.TerritoryEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * A read-only cartography-table preview of the settlement: vanilla map paper, the sampled terrain and the
 * territories on top (areas as translucent fills with an outline, posts, the patrol route, the settlement centre and
 * the player). The selected territory is drawn last and fully opaque, the others dimmer. Not interactive except for
 * a tooltip under the mouse; editing stays with the baton. A legend line sits below the map.
 */
public final class TerritoryMapWidget extends AbstractWidget {
    private static final String K = "screen.guardvillagersgarrison.board.map.";
    private static final Identifier PAPER = Identifier.withDefaultNamespace("textures/map/map_background.png");
    private static final int PAPER_SIZE = 64;
    /** Height of the legend line plus the gap above it. */
    public static final int LEGEND_H = 11;
    private static final int FILL_SELECTED = 0x55;
    private static final int FILL_DIM = 0x30;
    private static final int LINE_DIM = 0x99;
    private static final int HIT = 3;

    private final Font font;
    private final MapTerrain terrain;
    private final List<TerritoryEntry> territories;
    private final int selected;
    private final BlockPos centre;
    private final int size;

    private MapProjection projection;
    private double scale;
    private int ix;
    private int iy;
    private int in;

    /**
     * @param size the side of the square map in screen pixels; the widget is {@code size + LEGEND_H} high
     * @param selected index of the selected territory in {@code territories}, or -1
     */
    public TerritoryMapWidget(Font font, int x, int y, int size, MapTerrain terrain, List<TerritoryEntry> territories, int selected, BlockPos centre) {
        super(x, y, size, size + LEGEND_H, Component.translatable(K + "title"));
        this.font = font;
        this.terrain = terrain;
        this.territories = territories;
        this.selected = selected;
        this.centre = centre;
        this.size = size;
        this.active = false;
    }

    /** Paper border width for a map of this size. */
    private int inset() {
        return Math.max(3, size / 16);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int x = getX();
        int y = getY();
        g.blit(GuiPipeline.TEXTURED, PAPER, x, y, 0.0F, 0.0F, size, size, PAPER_SIZE, PAPER_SIZE, PAPER_SIZE, PAPER_SIZE);
        int inset = inset();
        ix = x + inset;
        iy = y + inset;
        in = size - 2 * inset;
        var level = Minecraft.getInstance().level;
        if (level != null) {
            projection = terrain.update(level, centre);
            scale = in / (double) projection.size();
            g.blit(GuiPipeline.TEXTURED, MapTexture.ID, ix, iy, 0.0F, 0.0F, in, in, projection.size(), projection.size(), projection.size(), projection.size());
            g.enableScissor(ix, iy, ix + in, iy + in);
            overlays(g);
            g.disableScissor();
            tooltip(g);
        }
        legend(g, y + size + 2);
    }

    // ---- overlays

    private void overlays(GuiGraphicsExtractor g) {
        for (int i = 0; i < territories.size(); i++) {
            if (i != selected) territory(g, i, false);
        }
        if (selected >= 0 && selected < territories.size()) territory(g, selected, true);
        sprite(g, Theme.MAP_CENTRE, centre.getX() + 0.5, centre.getZ() + 0.5, 7, 1.0F);
        var player = Minecraft.getInstance().player;
        if (player != null) {
            int px = screenX(player.getX());
            int py = screenZ(player.getZ());
            g.fill(px - 2, py - 2, px + 3, py + 3, TerritoryColours.OUTLINE);
            g.fill(px - 1, py - 1, px + 2, py + 2, 0xFFFFFFFF);
        }
    }

    private void territory(GuiGraphicsExtractor g, int index, boolean top) {
        var t = territories.get(index).territory();
        int colour = TerritoryColours.of(index);
        int fill = TerritoryColours.withAlpha(colour, top ? FILL_SELECTED : FILL_DIM);
        int line = top ? colour : TerritoryColours.withAlpha(colour, LINE_DIM);
        float alpha = top ? 1.0F : 0.6F;
        for (AreaEntry entry : t.areas()) area(g, entry, fill, line);
        List<BlockPos> patrol = t.patrol();
        for (int i = 1; i < patrol.size(); i++) {
            BlockPos a = patrol.get(i - 1);
            BlockPos b = patrol.get(i);
            segment(g, screenX(a.getX() + 0.5), screenZ(a.getZ() + 0.5), screenX(b.getX() + 0.5), screenZ(b.getZ() + 0.5), line);
        }
        for (BlockPos p : patrol) sprite(g, Theme.MAP_PATROL, p.getX() + 0.5, p.getZ() + 0.5, 3, alpha);
        for (Post p : t.posts()) sprite(g, Theme.MAP_POST, p.pos().getX() + 0.5, p.pos().getZ() + 0.5, 5, alpha);
    }

    /**
     * Fills the area row by row (exact for rectangles, per-row spans for circles) and outlines it 1 px wide. The rows
     * just above and below the map are computed too, so an area running off the map gets no outline at the map edge.
     */
    private void area(GuiGraphicsExtractor g, AreaEntry entry, int fill, int line) {
        int rows = in + 2;
        int[] lo = new int[rows];
        int[] hi = new int[rows];
        for (int i = 0; i < rows; i++) {
            int r = i - 1;
            int blockZ = (int) Math.floor(projection.minZ() + (r + 0.5) / scale * projection.blocksPerPixel());
            int[] span = MapAreaSpans.span(entry.area(), blockZ);
            if (span == null) continue;
            int a = ix + (int) Math.round(projection.pixelX(span[0]) * scale);
            int b = ix + (int) Math.round(projection.pixelX(span[1]) * scale);
            lo[i] = a;
            hi[i] = Math.max(b, a + 1);
        }
        // Fill: runs of rows with the same span in one call.
        for (int i = 1; i <= in; i++) {
            if (hi[i] <= lo[i]) continue;
            int end = i + 1;
            while (end <= in && lo[end] == lo[i] && hi[end] == hi[i]) end++;
            g.fill(Math.max(ix, lo[i]), iy + i - 1, Math.min(ix + in, hi[i]), iy + end - 1, fill);
            i = end - 1;
        }
        // Outline: columns with a covered neighbour above, below and to both sides are interior; the rest is line.
        for (int i = 1; i <= in; i++) {
            if (hi[i] <= lo[i]) continue;
            int ia = Math.max(lo[i] + 1, Math.max(lo[i - 1] < hi[i - 1] ? lo[i - 1] : Integer.MAX_VALUE, lo[i + 1] < hi[i + 1] ? lo[i + 1] : Integer.MAX_VALUE));
            int ib = Math.min(hi[i] - 1, Math.min(lo[i - 1] < hi[i - 1] ? hi[i - 1] : Integer.MIN_VALUE, lo[i + 1] < hi[i + 1] ? hi[i + 1] : Integer.MIN_VALUE));
            int y = iy + i - 1;
            if (ib <= ia) {
                hline(g, lo[i], hi[i], y, line);
            } else {
                hline(g, lo[i], ia, y, line);
                hline(g, ib, hi[i], y, line);
            }
        }
    }

    /** A 1 px row from x0 (inclusive) to x1 (exclusive), clipped to the map. */
    private void hline(GuiGraphicsExtractor g, int x0, int x1, int y, int colour) {
        int a = Math.max(ix, x0);
        int b = Math.min(ix + in, x1);
        if (b > a) g.fill(a, y, b, y + 1, colour);
    }

    /** A 1 px line between two screen points (Bresenham). */
    private void segment(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int colour) {
        int dx = Math.abs(x1 - x0);
        int dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        int x = x0;
        int y = y0;
        while (true) {
            if (x >= ix && x < ix + in && y >= iy && y < iy + in) g.fill(x, y, x + 1, y + 1, colour);
            if (x == x1 && y == y1) break;
            int e2 = 2 * err;
            if (e2 >= dy) {
                err += dy;
                x += sx;
            }
            if (e2 <= dx) {
                err += dx;
                y += sy;
            }
        }
    }

    private void sprite(GuiGraphicsExtractor g, Identifier id, double worldX, double worldZ, int px, float alpha) {
        int x = screenX(worldX) - px / 2;
        int y = screenZ(worldZ) - px / 2;
        if (x + px <= ix || y + px <= iy || x >= ix + in || y >= iy + in) return;
        g.blitSprite(GuiPipeline.TEXTURED, id, x, y, px, px, alpha);
    }

    private int screenX(double worldX) {
        return ix + (int) Math.round(projection.pixelX(worldX) * scale);
    }

    private int screenZ(double worldZ) {
        return iy + (int) Math.round(projection.pixelZ(worldZ) * scale);
    }

    // ---- tooltip

    private void tooltip(GuiGraphicsExtractor g) {
        int mx = g.mouseX();
        int my = g.mouseY();
        if (!isMouseOver(mx, my) || mx < ix || my < iy || mx >= ix + in || my >= iy + in) return;
        List<Component> lines = hit(mx, my);
        if (lines != null) g.setTooltipForNextFrame(font, lines, Optional.empty(), mx, my);
    }

    /** What is under the mouse: centre, post, patrol point, area (the selected territory first), else nothing. */
    private List<Component> hit(int mx, int my) {
        if (Math.abs(mx - screenX(centre.getX() + 0.5)) <= 4 && Math.abs(my - screenZ(centre.getZ() + 0.5)) <= 4) {
            return List.of(Component.translatable(K + "tip.centre"));
        }
        List<Integer> order = new ArrayList<>();
        if (selected >= 0 && selected < territories.size()) order.add(selected);
        for (int i = 0; i < territories.size(); i++) if (i != selected) order.add(i);
        for (int i : order) {
            var t = territories.get(i).territory();
            Component name = Component.literal(t.name());
            for (Post p : t.posts()) {
                if (near(mx, my, p.pos())) {
                    return List.of(name, Component.translatable(K + "tip.post", p.pos().getX(), p.pos().getY(), p.pos().getZ()));
                }
            }
            for (int k = 0; k < t.patrol().size(); k++) {
                if (near(mx, my, t.patrol().get(k))) return List.of(name, Component.translatable(K + "tip.patrol", k + 1, t.patrol().size()));
            }
        }
        int blockX = (int) Math.floor(projection.minX() + (mx - ix) / scale * projection.blocksPerPixel());
        int blockZ = (int) Math.floor(projection.minZ() + (my - iy) / scale * projection.blocksPerPixel());
        for (int i : order) {
            var t = territories.get(i).territory();
            for (AreaEntry entry : t.areas()) {
                if (!MapAreaSpans.covers(entry.area(), blockX, blockZ)) continue;
                Component what = switch (entry.area()) {
                    case RectArea r -> Component.translatable(K + "tip.rect", r.sizeX(), r.sizeY(), r.sizeZ());
                    case CircleArea c -> Component.translatable(K + "tip.circle", c.radius(), c.maxY() - c.minY() + 1);
                };
                return List.of(Component.literal(t.name()), what);
            }
        }
        return null;
    }

    private boolean near(int mx, int my, BlockPos p) {
        return Math.abs(mx - screenX(p.getX() + 0.5)) <= HIT && Math.abs(my - screenZ(p.getZ() + 0.5)) <= HIT;
    }

    // ---- legend

    private void legend(GuiGraphicsExtractor g, int y) {
        int colour = TerritoryColours.of(Math.max(0, selected));
        int x = getX();
        int ty = y + 1;
        Component areas = Component.translatable(K + "legend.areas");
        Component post = Component.translatable(K + "legend.post");
        Component patrol = Component.translatable(K + "legend.patrol");
        Swatch.draw(g, Swatch.Shape.SQUARE, x, y, colour);
        x += Swatch.SIZE + 3;
        g.text(font, areas, x, ty, Theme.MUTED, false);
        x += font.width(areas) + 7;
        Swatch.draw(g, Swatch.Shape.FLAG, x, y, colour);
        x += Swatch.SIZE + 3;
        g.text(font, post, x, ty, Theme.MUTED, false);
        x += font.width(post) + 7;
        for (int i = 0; i < 3; i++) g.blitSprite(GuiPipeline.TEXTURED, Theme.MAP_PATROL, x + i * 4, y + 3, 3, 3);
        x += 13;
        g.text(font, patrol, x, ty, Theme.MUTED, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
