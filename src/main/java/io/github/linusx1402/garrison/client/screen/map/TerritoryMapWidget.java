package io.github.linusx1402.garrison.client.screen.map;

import io.github.linusx1402.garrison.client.screen.TerritoryColours;
import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.client.screen.widget.Swatch;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.BlockedSpot;
import io.github.linusx1402.garrison.network.TerritoryStatus;
import java.util.UUID;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.client.orders.DisplayNames;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.LandShapes;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.network.TerritoryEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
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
 * the player). The selected territory is drawn last and fully opaque, the others dimmer. The view starts fitted to
 * the territories (plus the centre); the mouse wheel zooms around the cursor, dragging pans and a double-click goes
 * back to the fit, all inside the sampled square (kept in a {@link MapZoom} that outlives the widget). Nothing on the
 * map can be edited here; that stays with the orders scroll. A legend sits below the map and wraps inside its width.
 */
public final class TerritoryMapWidget extends AbstractWidget {
    private static final String K = "screen.guardvillagersgarrison.board.map.";
    private static final Identifier PAPER = Identifier.withDefaultNamespace("textures/map/map_background.png");
    private static final int PAPER_SIZE = 64;
    private static final int EDGE_SHADOW = 0x90000000;

    private static final int FILL_SELECTED = 0x55;
    private static final int FILL_DIM = 0x30;
    private static final int HIT = 3;

    private static final int ROW_H = 10;
    private static final int LEGEND_GAP = 2;
    /** Space around the territories in the zoomed view, in blocks, and the least the view may show. */
    private static final int MARGIN = 8;
    private static final int MIN_SPAN = 48;
    private static final int DARK_DIM = 0xB0;
    /** About 45 % opacity for the patrol routes and dots of the territories that are not selected. */
    private static final int DIM_ALPHA = 0x73;
    /** The closest zoom, in blocks across, and the span factor of one wheel notch. */
    private static final int ZOOM_MIN_SPAN = 16;
    private static final double ZOOM_STEP = 0.8;

    private final Font font;
    private final MapTerrain terrain;
    private final List<TerritoryEntry> territories;
    private final int selected;
    private final BlockPos centre;
    /** The settlement's claimed chunks; null while unknown (then only the first point of a route outside is marked). */
    private Set<ChunkPos> land;
    /** Border edges of the claim, and of the claim plus its padding; empty without land. Built once in {@link #land}. */
    private List<LandGeometry.Edge> claimEdges = List.of();
    private List<LandGeometry.Edge> paddingEdges = List.of();
    /** The settlement's name; empty when unknown. */
    private String settlementName = "";
    private final int size;
    private List<Legend> legend;
    private final MapZoom zoom;
    // Options for the Personal Guards map (M4-S5); the defaults leave the board's map as it was.
    private List<Marker> markers = List.of();
    private java.util.function.Consumer<UUID> markerClick;
    private boolean showCentre = true;
    private boolean fitPlayer;
    private int colourBase;
    private boolean boldRoute;
    private Component centreTip;

    /** A clickable guard marker: its world column, tooltip lines and whether it is the selected guard. */
    public record Marker(UUID id, double x, double z, List<Component> tip, boolean selected) {}

    private MapProjection projection;
    private MapProjection.View view;
    private int ix;
    private int iy;
    private int in;
    /** Drag distance in blocks not yet applied (the view moves in whole blocks). */
    private double panX;
    private double panZ;
    private boolean dragging;
    private int reach = -1;

    private enum Mark { AREAS, POST, PATROL, BEYOND, LAND }

    private record Legend(Mark mark, Component text, int width) {}

    /**
     * @param size the side of the square map in screen pixels; the widget is {@link #heightFor} high
     * @param selected index of the selected territory in {@code territories}, or -1
     */
    public TerritoryMapWidget(Font font, int x, int y, int size, MapTerrain terrain, MapZoom zoom, List<TerritoryEntry> territories, int selected, BlockPos centre) {
        super(x, y, size, size + legendHeight(font, size), Component.translatable(K + "title"));
        this.font = font;
        this.terrain = terrain;
        this.zoom = zoom;
        this.territories = territories;
        this.selected = selected;
        this.centre = centre;
        this.size = size;
        this.legend = withoutLand(legendItems(font));
        // Active for the wheel and dragging; kept out of keyboard focus (nextFocusPath) and silent (playDownSound).
    }

    /**
     * Tells the map the claimed chunks: it marks the patrol points outside them and draws the claim border. A
     * non-empty claim also adds the "Land" legend entry and is part of the zoom fit.
     */
    public TerritoryMapWidget land(Set<ChunkPos> chunks) {
        this.land = chunks;
        this.reach = -1;
        boolean any = chunks != null && !chunks.isEmpty();
        claimEdges = any ? LandGeometry.outline(chunks) : List.of();
        paddingEdges = any ? LandGeometry.outline(LandGeometry.dilate(chunks)) : List.of();
        List<Legend> items = legendItems(font);
        legend = any ? items : withoutLand(items);
        return this;
    }

    /** The settlement's name for the narration title ("Map of Hohenbrück") and the centre's tooltip. */
    public TerritoryMapWidget named(String name) {
        this.settlementName = name;
        if (!name.isEmpty()) setMessage(Component.translatable(K + "title_named", name));
        return this;
    }

    /** No legend under the map: the widget is just the square. */
    public TerritoryMapWidget compact() {
        this.legend = List.of();
        setHeight(size);
        return this;
    }

    /** Guard markers on top of the territories; {@code onClick} gets the id of a marker that was clicked. */
    public TerritoryMapWidget markers(List<Marker> markers, java.util.function.Consumer<UUID> onClick) {
        this.markers = markers;
        this.markerClick = onClick;
        return this;
    }

    /** Whether the settlement-centre sprite is drawn at the centre point (the personal map draws it for the camp only). */
    public TerritoryMapWidget showCentre(boolean show, Component tip) {
        this.showCentre = show;
        this.centreTip = tip;
        return this;
    }

    /** The zoom fit also takes in the player, so the player stays on the map next to a far camp. */
    public TerritoryMapWidget fitPlayer() {
        this.fitPlayer = true;
        return this;
    }

    /** Draws patrol routes as a lighter 3 px line with a 1 px dark edge (small personal map); default off. */
    public TerritoryMapWidget boldRoute() {
        this.boldRoute = true;
        return this;
    }

    /** Shifts the palette index of the territories (the camp has a colour of its own). */
    public TerritoryMapWidget colourBase(int base) {
        this.colourBase = base;
        return this;
    }

    /** Height of a map of this side with its legend (the legend wraps inside the map's width). */
    public static int heightFor(Font font, int size) {
        return size + legendHeight(font, size);
    }

    private static int legendHeight(Font font, int size) {
        return LEGEND_GAP + legendRows(legendItems(font), size) * ROW_H;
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
            projection = MapProjection.bounded(centre.getX(), centre.getZ(), reach());
            view = zoom.resolve(zoomKey(), fit());
            terrain.update(level, projection, view.minX(), view.minZ(), view.span());
            g.blit(GuiPipeline.TEXTURED, MapTexture.ID, ix, iy, 0.0F, 0.0F, in, in, MapTiles.TEX, MapTiles.TEX, MapTiles.TEX, MapTiles.TEX);
            g.enableScissor(ix, iy, ix + in, iy + in);
            overlays(g);
            g.disableScissor();
            tooltip(g);
        }
        legend(g, y + size + LEGEND_GAP);
    }

    /**
     * The part of the sampled square that is shown: the selected territory (areas, posts, patrol points) plus a margin,
     * or with nothing selected every territory and the centre.
     */
    private MapProjection.View fit() {
        MapProjection.Box box = new MapProjection.Box();
        if (selected >= 0 && selected < territories.size()) {
            include(box, territories.get(selected));
        } else {
            if (showCentre) box.include(centre.getX(), centre.getZ());
            for (TerritoryEntry entry : territories) include(box, entry);
            includeLand(box);
        }
        var player = Minecraft.getInstance().player;
        if (fitPlayer && player != null) box.include((int) Math.floor(player.getX()), (int) Math.floor(player.getZ()));
        if (box.isEmpty()) box.include(centre.getX(), centre.getZ());
        return projection.view(box, MARGIN, MIN_SPAN);
    }

    /** How far (blocks, on either axis) anything the map shows lies from the centre: the bounds grow to hold it. */
    private int reach() {
        if (reach < 0) {
            MapProjection.Box box = new MapProjection.Box();
            for (TerritoryEntry entry : territories) include(box, entry);
            includeLand(box);
            reach = box.isEmpty() ? 0 : box.reachFrom(centre.getX(), centre.getZ());
        }
        return reach;
    }

    /** What a zoom belongs to: the selection and the sampled square. */
    private Object zoomKey() {
        Object sel = selected >= 0 && selected < territories.size() ? territories.get(selected).territory().id() : "all";
        return List.of(sel, projection);
    }

    // ---- zoom and pan

    /** Only the inner map takes the mouse, not its paper border or the legend. */
    @Override
    public boolean isMouseOver(double mx, double my) {
        return super.isMouseOver(mx, my) && in > 0 && mx >= ix && my >= iy && mx < ix + in && my < iy + in;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (scrollY == 0 || view == null || projection == null || !isMouseOver(mx, my)) return false;
        double ax = view.minX() + (mx - ix) / in * view.span();
        double az = view.minZ() + (my - iy) / in * view.span();
        view = projection.zoom(view, scrollY > 0 ? ZOOM_STEP : 1 / ZOOM_STEP, ax, az, ZOOM_MIN_SPAN);
        zoom.set(zoomKey(), view);
        return true;
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (markerClick != null && view != null) {
            Marker m = markerAt((int) event.x(), (int) event.y());
            if (m != null) {
                dragging = false;
                markerClick.accept(m.id());
                return;
            }
        }
        panX = 0;
        panZ = 0;
        dragging = !doubleClick;
        if (doubleClick) zoom.reset();
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        if (view == null || projection == null || in <= 0) return;
        panX -= dx * view.span() / in;
        panZ -= dy * view.span() / in;
        int bx = (int) panX;
        int bz = (int) panZ;
        if (bx == 0 && bz == 0) return;
        panX -= bx;
        panZ -= bz;
        view = projection.pan(view, bx, bz);
        zoom.set(zoomKey(), view);
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        dragging = false;
    }

    @Override
    public void playDownSound(SoundManager soundManager) {}

    @Override
    public ComponentPath nextFocusPath(FocusNavigationEvent navigationEvent) {
        return null;
    }

    /** The claim's bounding box (whole chunks) joins the fit; nothing for an empty claim. */
    private void includeLand(MapProjection.Box box) {
        if (land == null) return;
        for (ChunkPos c : land) {
            box.include(c.x() * 16, c.z() * 16);
            box.include(c.x() * 16 + 16, c.z() * 16 + 16);
        }
    }

    private static void include(MapProjection.Box box, TerritoryEntry entry) {
        var t = entry.territory();
        for (AreaEntry a : t.areas()) {
            int[] b = a.area().bounds();
            box.include(b[0], b[2]);
            box.include(b[3], b[5]);
        }
        for (Post p : t.posts()) box.include(p.pos().getX(), p.pos().getZ());
        for (PatrolRoute r : t.routes()) for (BlockPos p : r.points()) box.include(p.getX(), p.getZ());
    }

    /**
     * Screen position of a world column on the map as drawn last frame ({x, y}), or null before the first draw. For
     * tests and shot drivers that need to put the mouse on a marker.
     */
    public int[] screenOf(double worldX, double worldZ) {
        if (view == null) return null;
        int left = getX() + inset();
        int top = getY() + inset();
        return new int[] {left + (int) Math.round(view.fractionX(worldX) * in), top + (int) Math.round(view.fractionZ(worldZ) * in)};
    }

    // ---- overlays

    /**
     * The claim border: padding as a thin outline, the claim as a solid 2 px line. Whole pixels, so it stays
     * crisp at every zoom; the mapping is {@link LandOutline}.
     */
    private void landBorder(GuiGraphicsExtractor g) {
        if (claimEdges.isEmpty()) return;
        for (LandOutline.Seg s : LandOutline.segments(paddingEdges, view.minX(), view.minZ(), view.span(), ix, iy, in)) {
            g.fill(s.x0() - 1, s.y0() - 1, s.x1() + 2, s.y1() + 2, EDGE_SHADOW);
            g.fill(s.x0(), s.y0(), s.x1() + 1, s.y1() + 1, Theme.LAND_PADDING);
        }
        for (LandOutline.Seg s : LandOutline.segments(claimEdges, view.minX(), view.minZ(), view.span(), ix, iy, in)) {
            g.fill(s.x0() - 2, s.y0() - 2, s.x1() + 2, s.y1() + 2, EDGE_SHADOW);
            g.fill(s.x0() - 1, s.y0() - 1, s.x1() + 1, s.y1() + 1, Theme.LAND_LINE);
        }
    }

    private void overlays(GuiGraphicsExtractor g) {
        landBorder(g);
        for (int i = 0; i < territories.size(); i++) {
            if (i != selected) territory(g, i, false);
        }
        if (selected >= 0 && selected < territories.size()) territory(g, selected, true);
        // Warnings on top of every territory, at full strength: blocked spots and shapes with a stuck guard.
        for (TerritoryEntry entry : territories) warnings(g, entry);
        if (showCentre) sprite(g, Theme.MAP_CENTRE, centre.getX() + 0.5, centre.getZ() + 0.5, 7, 1.0F);
        for (Marker m : markers) marker(g, m);
        var player = Minecraft.getInstance().player;
        if (player != null) {
            int px = screenX(player.getX());
            int py = screenZ(player.getZ());
            g.fill(px - 2, py - 2, px + 3, py + 3, TerritoryColours.OUTLINE);
            g.fill(px - 1, py - 1, px + 2, py + 2, 0xFFFFFFFF);
        }
    }

    /** A 5 px dot with a dark edge (yellow with a frame when selected); a fixed size, whatever the map zoom. */
    private void marker(GuiGraphicsExtractor g, Marker m) {
        int x = screenX(m.x());
        int y = screenZ(m.z());
        if (x < ix || y < iy || x >= ix + in || y >= iy + in) return;
        if (m.selected()) ring(g, x, y, 4, 0xFFFFFFFF);
        g.fill(x - 3, y - 3, x + 4, y + 4, TerritoryColours.OUTLINE);
        g.fill(x - 2, y - 2, x + 3, y + 3, m.selected() ? 0xFFFFE04A : 0xFF5BD35B);
    }

    private Marker markerAt(int mx, int my) {
        if (view == null || in <= 0 || mx < ix || my < iy || mx >= ix + in || my >= iy + in) return null;
        for (int i = markers.size() - 1; i >= 0; i--) {
            Marker m = markers.get(i);
            if (Math.abs(mx - screenX(m.x())) <= HIT + 1 && Math.abs(my - screenZ(m.z())) <= HIT + 1) return m;
        }
        return null;
    }

    private void territory(GuiGraphicsExtractor g, int index, boolean top) {
        var t = territories.get(index).territory();
        int colour = TerritoryColours.of(index + colourBase);
        int fill = TerritoryColours.withAlpha(colour, top ? FILL_SELECTED : FILL_DIM);
        int dark = top ? TerritoryColours.OUTLINE : TerritoryColours.withAlpha(TerritoryColours.OUTLINE, DARK_DIM);
        int routeDark = top ? TerritoryColours.OUTLINE : TerritoryColours.withAlpha(TerritoryColours.OUTLINE, DIM_ALPHA);
        float alpha = top ? 1.0F : DIM_ALPHA / 255.0F;
        for (AreaEntry entry : t.areas()) area(g, entry, fill, top ? colour : TerritoryColours.withAlpha(colour, 0xCC), dark);
        // Solid routes drawn through masks, so a translucent (dim) route has the same alpha along its whole length.
        boolean[] core = new boolean[in * in];
        boolean[] edge = new boolean[in * in];
        for (PatrolRoute r : t.routes()) {
            List<BlockPos> pts = r.points();
            for (int i = 1; i < pts.size(); i++) segment(core, edge, pts.get(i - 1), pts.get(i), top);
            // The finish: the last point links back to the join point.
            if (r.join().isPresent() && pts.size() >= 2) segment(core, edge, pts.getLast(), pts.get(r.join().get()), top);
            else if (r.join().isEmpty() && pts.size() >= 3) segment(core, edge, pts.getLast(), pts.getFirst(), top);
        }
        paint(g, edge, core, in, ix, iy, routeDark);
        int routeColour = boldRoute ? TerritoryColours.lighten(colour, 0.45F) : colour;
        paint(g, core, null, in, ix, iy, top ? routeColour : TerritoryColours.withAlpha(routeColour, DIM_ALPHA));
        for (PatrolRoute r : t.routes()) {
            for (BlockPos p : r.points()) sprite(g, Theme.MAP_PATROL, p.getX() + 0.5, p.getZ() + 0.5, top ? 5 : 4, alpha);
        }
        for (Post p : t.posts()) sprite(g, Theme.MAP_POST, p.pos().getX() + 0.5, p.pos().getZ() + 0.5, 7, alpha);
    }

    /**
     * A red cross on each blocked post or patrol point, and an amber "!" badge on each post, route (at its first
     * point) or area (at its middle) that has a stuck guard. The tooltip says what they mean.
     */
    private void warnings(GuiGraphicsExtractor g, TerritoryEntry entry) {
        TerritoryStatus status = entry.status();
        if (status.blocked().isEmpty() && status.stuck().isEmpty() && status.outsideLand().isEmpty()) return;
        beyond(g, entry);
        for (BlockedSpot b : status.blocked()) cross(g, screenX(b.pos().getX() + 0.5), screenZ(b.pos().getZ() + 0.5));
        var t = entry.territory();
        for (Post p : t.posts()) {
            if (!status.stuckAt(p.id()).isEmpty()) badge(g, p.pos().getX() + 0.5, p.pos().getZ() + 0.5);
        }
        for (PatrolRoute r : t.routes()) {
            if (!r.points().isEmpty() && !status.stuckAt(r.id()).isEmpty()) badge(g, r.points().getFirst().getX() + 0.5, r.points().getFirst().getZ() + 0.5);
        }
        for (AreaEntry a : t.areas()) {
            if (status.stuckAt(a.id()).isEmpty()) continue;
            int[] b = a.area().bounds();
            badge(g, (b[0] + b[3]) / 2.0 + 0.5, (b[2] + b[5]) / 2.0 + 0.5);
        }
    }

    /** An amber frame around each post, patrol point or area middle outside the settlement's land: they still work, but cannot be extended. */
    private void beyond(GuiGraphicsExtractor g, TerritoryEntry entry) {
        TerritoryStatus status = entry.status();
        if (status.outsideLand().isEmpty()) return;
        var t = entry.territory();
        for (Post p : t.posts()) {
            if (status.isBeyondReach(p.id())) frame(g, screenX(p.pos().getX() + 0.5), screenZ(p.pos().getZ() + 0.5));
        }
        for (PatrolRoute r : t.routes()) {
            if (!status.isBeyondReach(r.id())) continue;
            boolean any = false;
            for (BlockPos pt : r.points()) {
                if (land != null && LandShapes.inside(pt, land)) continue;
                frame(g, screenX(pt.getX() + 0.5), screenZ(pt.getZ() + 0.5));
                any = true;
                if (land == null) break;
            }
            if (!any && !r.points().isEmpty()) frame(g, screenX(r.points().getFirst().getX() + 0.5), screenZ(r.points().getFirst().getZ() + 0.5));
        }
        for (AreaEntry a : t.areas()) {
            if (!status.isBeyondReach(a.id())) continue;
            int[] b = a.area().bounds();
            // The whole area gets the amber outline (clipped to the map), so a far area shows even when its middle is off the map.
            int x0 = screenX(b[0]);
            int z0 = screenZ(b[2]);
            int x1 = screenX(b[3] + 1.0);
            int z1 = screenZ(b[5] + 1.0);
            g.fill(x0 - 1, z0 - 1, x1 + 1, z0 + 2, TerritoryColours.OUTLINE);
            g.fill(x0 - 1, z1 - 2, x1 + 1, z1 + 1, TerritoryColours.OUTLINE);
            g.fill(x0 - 1, z0 - 1, x0 + 2, z1 + 1, TerritoryColours.OUTLINE);
            g.fill(x1 - 2, z0 - 1, x1 + 1, z1 + 1, TerritoryColours.OUTLINE);
            g.fill(x0, z0, x1, z0 + 1, Theme.BEYOND_REACH);
            g.fill(x0, z1 - 1, x1, z1, Theme.BEYOND_REACH);
            g.fill(x0, z0, x0 + 1, z1, Theme.BEYOND_REACH);
            g.fill(x1 - 1, z0, x1, z1, Theme.BEYOND_REACH);
            frame(g, screenX((b[0] + b[3]) / 2.0 + 0.5), screenZ((b[2] + b[5]) / 2.0 + 0.5));
        }
    }

    /** An 11 x 11 px amber square outline, 2 px thick with a dark edge: a fixed size, whatever the map zoom. */
    private static void frame(GuiGraphicsExtractor g, int cx, int cy) {
        int r = 5;
        ring(g, cx, cy, r + 1, TerritoryColours.OUTLINE);
        ring(g, cx, cy, r, Theme.BEYOND_REACH);
        ring(g, cx, cy, r - 1, Theme.BEYOND_REACH);
        ring(g, cx, cy, r - 2, TerritoryColours.OUTLINE);
    }

    /** A 1 px square outline at distance {@code r} from the centre. */
    private static void ring(GuiGraphicsExtractor g, int cx, int cy, int r, int colour) {
        g.fill(cx - r, cy - r, cx + r + 1, cy - r + 1, colour);
        g.fill(cx - r, cy + r, cx + r + 1, cy + r + 1, colour);
        g.fill(cx - r, cy - r + 1, cx - r + 1, cy + r, colour);
        g.fill(cx + r, cy - r + 1, cx + r + 1, cy + r, colour);
    }

    /** The cross reaches this far from its centre, in GUI px: a fixed size, whatever the map zoom. */
    private static final int CROSS_RADIUS = 3;

    /** A 7 px red cross, 2 px thick, with a dark edge, centred on the spot. */
    private static void cross(GuiGraphicsExtractor g, int cx, int cy) {
        for (int i = -CROSS_RADIUS; i <= CROSS_RADIUS; i++) {
            g.fill(cx + i - 1, cy + i - 1, cx + i + 3, cy + i + 3, TerritoryColours.OUTLINE);
            g.fill(cx + i - 1, cy - i - 1, cx + i + 3, cy - i + 3, TerritoryColours.OUTLINE);
        }
        for (int i = -CROSS_RADIUS; i <= CROSS_RADIUS; i++) {
            g.fill(cx + i, cy + i, cx + i + 2, cy + i + 2, Theme.NEGATIVE);
            g.fill(cx + i, cy - i, cx + i + 2, cy - i + 2, Theme.NEGATIVE);
        }
    }

    /** An amber badge (9 x 13 px) with a bold "!" just above and right of the spot, so the marker under it stays visible. */
    private void badge(GuiGraphicsExtractor g, double worldX, double worldZ) {
        int x = screenX(worldX) + 2;
        int y = screenZ(worldZ) - 14;
        g.fill(x, y, x + 9, y + 13, TerritoryColours.OUTLINE);
        g.fill(x + 1, y + 1, x + 8, y + 12, 0xFFE8A33A);
        Component mark = Component.literal("!");
        int tx = x + 4 - (font.width(mark) + 1) / 2;
        g.text(font, mark, tx, y + 3, TerritoryColours.OUTLINE, false);
        g.text(font, mark, tx + 1, y + 3, TerritoryColours.OUTLINE, false);
    }

    private void segment(boolean[] core, boolean[] edge, BlockPos a, BlockPos b, boolean top) {
        int x0 = screenX(a.getX() + 0.5);
        int z0 = screenZ(a.getZ() + 0.5);
        int x1 = screenX(b.getX() + 0.5);
        int z1 = screenZ(b.getZ() + 0.5);
        route(core, in, ix, iy, x0, z0, x1, z1, top || boldRoute ? -1 : 0, 2);
        route(edge, in, ix, iy, x0, z0, x1, z1, top || boldRoute ? -2 : -1, 3);
    }

    /**
     * Fills the area row by row (exact for rectangles, per-row spans for circles), draws a 1 px outline in the
     * territory colour on its edge pixels and a 1 px dark outline just outside them. The rows just above and below the
     * map are computed too, so an area running off the map gets no outline at the map edge.
     */
    private void area(GuiGraphicsExtractor g, AreaEntry entry, int fill, int line, int dark) {
        int rows = in + 2;
        int[] lo = new int[rows];
        int[] hi = new int[rows];
        for (int i = 0; i < rows; i++) {
            int blockZ = view.blockZ((i - 1 + 0.5) / in);
            int[] span = MapAreaSpans.span(entry.area(), blockZ);
            if (span == null) continue;
            int a = ix + (int) Math.round(view.fractionX(span[0]) * in);
            int b = ix + (int) Math.round(view.fractionX(span[1]) * in);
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
        // Outline: a covered pixel with an uncovered neighbour is edge (colour); an uncovered one next to a covered one is dark.
        for (int i = 1; i <= in; i++) {
            if (hi[i - 1] <= lo[i - 1] && hi[i] <= lo[i] && hi[i + 1] <= lo[i + 1]) continue;
            int from = Math.min(lo[i], Math.min(lo[i - 1], lo[i + 1])) - 1;
            int to = Math.max(hi[i], Math.max(hi[i - 1], hi[i + 1])) + 1;
            from = Math.max(ix, from);
            to = Math.min(ix + in, to);
            int y = iy + i - 1;
            int runStart = from;
            int runKind = 0;
            for (int x = from; x <= to; x++) {
                int kind = 0;
                if (x < to) {
                    boolean c = covered(lo, hi, i, x);
                    boolean n = covered(lo, hi, i, x - 1) || covered(lo, hi, i, x + 1) || covered(lo, hi, i - 1, x) || covered(lo, hi, i + 1, x);
                    boolean all = covered(lo, hi, i, x - 1) && covered(lo, hi, i, x + 1) && covered(lo, hi, i - 1, x) && covered(lo, hi, i + 1, x);
                    kind = c ? (all ? 0 : 1) : (n ? 2 : 0);
                }
                if (kind != runKind) {
                    if (runKind != 0) g.fill(runStart, y, x, y + 1, runKind == 1 ? line : dark);
                    runStart = x;
                    runKind = kind;
                }
            }
        }
    }

    private static boolean covered(int[] lo, int[] hi, int row, int x) {
        return row >= 0 && row < lo.length && x >= lo[row] && x < hi[row];
    }

    /**
     * Marks the pixels of a line between two screen points (Bresenham) in {@code mask}, a grid {@code w} wide whose
     * top-left is the screen pixel ({@code ox}, {@code oy}): a square {@code lo..hi} (exclusive) around each step, so
     * the line is {@code hi - lo} px wide. Pixels outside the grid are dropped.
     */
    private static void route(boolean[] mask, int w, int ox, int oy, int x0, int y0, int x1, int y1, int lo, int hi) {
        int h = mask.length / w;
        int dx = Math.abs(x1 - x0);
        int dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        int x = x0;
        int y = y0;
        while (true) {
            for (int py = Math.max(0, y + lo - oy); py < Math.min(h, y + hi - oy); py++) {
                for (int px = Math.max(0, x + lo - ox); px < Math.min(w, x + hi - ox); px++) mask[py * w + px] = true;
            }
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

    /** Fills every pixel set in {@code mask} but not in {@code except} (may be null) once, in runs per row. */
    private static void paint(GuiGraphicsExtractor g, boolean[] mask, boolean[] except, int w, int ox, int oy, int colour) {
        int h = mask.length / w;
        for (int y = 0; y < h; y++) {
            int start = -1;
            for (int x = 0; x <= w; x++) {
                boolean on = x < w && mask[y * w + x] && (except == null || !except[y * w + x]);
                if (on && start < 0) start = x;
                if (!on && start >= 0) {
                    g.fill(ox + start, oy + y, ox + x, oy + y + 1, colour);
                    start = -1;
                }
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
        return ix + (int) Math.round(view.fractionX(worldX) * in);
    }

    private int screenZ(double worldZ) {
        return iy + (int) Math.round(view.fractionZ(worldZ) * in);
    }

    // ---- tooltip

    private void tooltip(GuiGraphicsExtractor g) {
        int mx = g.mouseX();
        int my = g.mouseY();
        if (mx < ix || my < iy || mx >= ix + in || my >= iy + in) return;
        if (dragging) return;
        List<Component> lines = hit(mx, my);
        if (lines == null) {
            Component hint = Component.translatable(K + "tip.zoom").withStyle(ChatFormatting.GRAY);
            lines = zoom.zoomed() ? List.of(hint, Component.translatable(K + "tip.reset").withStyle(ChatFormatting.GRAY)) : List.of(hint);
        }
        g.setTooltipForNextFrame(font, lines, Optional.empty(), mx, my);
    }

    /** What is under the mouse: centre, post, patrol point, area (the selected territory first), else nothing. */
    private List<Component> hit(int mx, int my) {
        Marker marker = markerAt(mx, my);
        if (marker != null) return marker.tip();
        if (showCentre && Math.abs(mx - screenX(centre.getX() + 0.5)) <= 4 && Math.abs(my - screenZ(centre.getZ() + 0.5)) <= 4) {
            if (centreTip != null) return List.of(centreTip);
            return List.of(settlementName.isEmpty() ? Component.translatable(K + "tip.centre") : Component.translatable(K + "tip.centre_named", settlementName));
        }
        List<Integer> order = new ArrayList<>();
        if (selected >= 0 && selected < territories.size()) order.add(selected);
        for (int i = 0; i < territories.size(); i++) if (i != selected) order.add(i);
        for (int i : order) {
            var t = territories.get(i).territory();
            TerritoryStatus status = territories.get(i).status();
            Component name = Component.literal(t.name());
            for (int n = 0; n < t.posts().size(); n++) {
                Post p = t.posts().get(n);
                if (near(mx, my, p.pos())) {
                    return withWarnings(List.of(name, Component.translatable(K + "tip.post", DisplayNames.post(p.name(), n), p.pos().getX(), p.pos().getY(), p.pos().getZ())),
                            status.blockedAt(p.id(), BlockedSpot.POST), status.stuckAt(p.id()), beyondLine(status, p.id()));
                }
            }
            for (int n = 0; n < t.routes().size(); n++) {
                PatrolRoute r = t.routes().get(n);
                for (int k = 0; k < r.points().size(); k++) {
                    if (near(mx, my, r.points().get(k))) {
                        return withWarnings(List.of(name, Component.translatable(K + "tip.patrol", DisplayNames.route(r.name(), n), k + 1, r.points().size())),
                                status.blockedAt(r.id(), k), status.stuckAt(r.id()),
                                land != null && LandShapes.inside(r.points().get(k), land) ? null : beyondLine(status, r.id()));
                    }
                }
            }
        }
        int blockX = view.blockX((mx - ix) / (double) in);
        int blockZ = view.blockZ((my - iy) / (double) in);
        for (int i : order) {
            var t = territories.get(i).territory();
            for (int n = 0; n < t.areas().size(); n++) {
                AreaEntry entry = t.areas().get(n);
                if (!MapAreaSpans.covers(entry.area(), blockX, blockZ)) continue;
                Component what = switch (entry.area()) {
                    case RectArea r -> Component.translatable(K + "tip.rect", r.sizeX(), r.sizeY(), r.sizeZ());
                    case CircleArea c -> Component.translatable(K + "tip.circle", c.radius(), c.maxY() - c.minY() + 1);
                };
                // The camp's one area carries the camp label as its name: say it once, not twice.
                String areaName = DisplayNames.area(entry.name(), n);
                List<Component> lines = areaName.equals(t.name()) ? List.of(Component.literal(t.name()), what)
                        : List.of(Component.literal(t.name()), Component.literal(areaName), what);
                return withWarnings(lines,
                        null, territories.get(i).status().stuckAt(entry.id()), beyondLine(territories.get(i).status(), entry.id()));
            }
        }
        return null;
    }

    /** Most stuck guard names listed in one tooltip line; the rest are counted. */
    private static final int STUCK_NAMES = 3;

    /** Adds "Blocked: no floor" and "Stuck: Bob, Ann" lines to a tooltip when they apply. */
    private List<Component> withWarnings(List<Component> lines, BlockedSpot blocked, List<String> stuck, Component beyond) {
        if (blocked == null && stuck.isEmpty() && beyond == null) return lines;
        List<Component> out = new ArrayList<>(lines);
        if (blocked != null) {
            String key = "no_headroom".equals(blocked.reason()) ? K + "tip.blocked_no_headroom" : K + "tip.blocked_no_floor";
            out.add(Component.translatable(key).withColor(0xFFFF6E5E));
        }
        if (!stuck.isEmpty()) {
            String names = String.join(", ", stuck.subList(0, Math.min(STUCK_NAMES, stuck.size())));
            Component line = stuck.size() <= STUCK_NAMES ? Component.translatable(K + "tip.stuck", names)
                    : Component.translatable(K + "tip.stuck_more", names, stuck.size() - STUCK_NAMES);
            out.add(line.copy().withColor(0xFFFFB347));
        }
        if (beyond != null) out.add(beyond);
        return out;
    }

    /** "Outside the settlement's land" for a shape in the status's beyond list, else null. */
    private Component beyondLine(TerritoryStatus status, java.util.UUID shape) {
        return status.isBeyondReach(shape) ? Component.translatable(K + "tip.beyond").copy().withColor(0xFFFFB347) : null;
    }

    private boolean near(int mx, int my, BlockPos p) {
        return Math.abs(mx - screenX(p.getX() + 0.5)) <= HIT && Math.abs(my - screenZ(p.getZ() + 0.5)) <= HIT;
    }

    // ---- legend

    private static final int PATROL_SAMPLE = 14;

    private static List<Legend> withoutLand(List<Legend> items) {
        return items.stream().filter(l -> l.mark() != Mark.LAND).toList();
    }

    private static List<Legend> legendItems(Font font) {
        List<Legend> items = new ArrayList<>();
        Component areas = Component.translatable(K + "legend.areas");
        Component post = Component.translatable(K + "legend.post");
        Component patrol = Component.translatable(K + "legend.patrol");
        items.add(new Legend(Mark.AREAS, areas, Swatch.SIZE + 3 + font.width(areas)));
        items.add(new Legend(Mark.POST, post, Swatch.SIZE + 3 + font.width(post)));
        items.add(new Legend(Mark.PATROL, patrol, PATROL_SAMPLE + 3 + font.width(patrol)));
        Component beyond = Component.translatable(K + "legend.beyond");
        items.add(new Legend(Mark.BEYOND, beyond, Swatch.SIZE + 3 + font.width(beyond)));
        Component landText = Component.translatable(K + "legend.land");
        items.add(new Legend(Mark.LAND, landText, Swatch.SIZE + 3 + font.width(landText)));
        return items;
    }

    /** Rows needed when the items are placed left to right with a 7 px gap and wrap at {@code width}. */
    private static int legendRows(List<Legend> items, int width) {
        int rows = 1;
        int x = 0;
        for (Legend item : items) {
            if (x > 0 && x + item.width() > width) {
                rows++;
                x = 0;
            }
            x += item.width() + 7;
        }
        return rows;
    }

    private void legend(GuiGraphicsExtractor g, int top) {
        int colour = TerritoryColours.of(Math.max(0, selected) + colourBase);
        int x = 0;
        int y = top;
        for (Legend item : legend) {
            if (x > 0 && x + item.width() > size) {
                x = 0;
                y += ROW_H;
            }
            int left = getX() + x;
            int textX;
            switch (item.mark()) {
                case AREAS -> {
                    Swatch.draw(g, Swatch.Shape.SQUARE, left, y, colour);
                    textX = left + Swatch.SIZE + 3;
                }
                case POST -> {
                    Swatch.draw(g, Swatch.Shape.FLAG, left, y, colour);
                    textX = left + Swatch.SIZE + 3;
                }
                case LAND -> {
                    // The border as on the map: the claim line over the padding outline.
                    g.fill(left, y + 1, left + Swatch.SIZE, y + 2, Theme.LAND_PADDING);
                    g.fill(left, y + 3, left + Swatch.SIZE, y + 5, Theme.LAND_LINE);
                    textX = left + Swatch.SIZE + 3;
                }
                case BEYOND -> {
                    // The map's amber frame, scaled to the swatch.
                    int cx = left + Swatch.SIZE / 2;
                    int cy = y + Swatch.SIZE / 2;
                    ring(g, cx, cy, 4, TerritoryColours.OUTLINE);
                    ring(g, cx, cy, 3, Theme.BEYOND_REACH);
                    ring(g, cx, cy, 2, Theme.BEYOND_REACH);
                    ring(g, cx, cy, 1, TerritoryColours.OUTLINE);
                    textX = left + Swatch.SIZE + 3;
                }
                default -> {
                    // The same line style as on the map: 3 px line with a dark edge, a dot at each end.
                    int cy = y + 3;
                    boolean[] core = new boolean[PATROL_SAMPLE * 8];
                    boolean[] edge = new boolean[PATROL_SAMPLE * 8];
                    route(core, PATROL_SAMPLE, left, y - 1, left + 2, cy, left + PATROL_SAMPLE - 3, cy, -1, 2);
                    route(edge, PATROL_SAMPLE, left, y - 1, left + 2, cy, left + PATROL_SAMPLE - 3, cy, -2, 3);
                    paint(g, edge, core, PATROL_SAMPLE, left, y - 1, TerritoryColours.OUTLINE);
                    paint(g, core, null, PATROL_SAMPLE, left, y - 1, colour);
                    g.blitSprite(GuiPipeline.TEXTURED, Theme.MAP_PATROL, left, cy - 2, 5, 5, 1.0F);
                    g.blitSprite(GuiPipeline.TEXTURED, Theme.MAP_PATROL, left + PATROL_SAMPLE - 5, cy - 2, 5, 5, 1.0F);
                    textX = left + PATROL_SAMPLE + 3;
                }
            }
            g.text(font, item.text(), textX, y + 1, Theme.TEXT, false);
            x += item.width() + 7;
        }
    }


    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
