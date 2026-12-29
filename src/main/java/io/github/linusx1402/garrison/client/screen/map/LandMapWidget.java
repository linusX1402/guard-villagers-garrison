package io.github.linusx1402.garrison.client.screen.map;

import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.client.screen.map.LandSelection.Kind;
import io.github.linusx1402.garrison.client.screen.map.LandSelection.Lock;
import io.github.linusx1402.garrison.client.screen.map.LandSelection.Mark;
import io.github.linusx1402.garrison.client.screen.map.LandSelection.Paint;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.network.LandInfo;
import io.github.linusx1402.garrison.network.NeighbourLand;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;

/**
 * Chunk map of a settlement's land. North is up. Two uses:
 * <ul>
 *   <li>{@link #interactive}: the Land page. Left click or drag marks chunks through a {@link LandSelection}, the wheel
 *       zooms (4 to 16 px per chunk), right or middle drag moves the view. Tooltips explain every chunk.</li>
 *   <li>{@link #preview}: the home page. Shows the whole claim with the markers, no selection, no tooltip, no zoom. A click
 *       calls the callback.</li>
 * </ul>
 * Everything is drawn on whole pixels. Own land is a fill with a line along the border of the claim, the ring around it is
 * hatched, other settlements get a muted colour from their name. Markers: the settlement centre (cross), the desk (amber
 * square, top left), the player's chunk (blue dot, bottom right), chunks that cannot be released (padlock).
 */
public final class LandMapWidget extends AbstractWidget {
    private static final String K = "screen.guardvillagersgarrison.board.land.map.";

    public static final int CELL_MIN = 2;
    public static final int CELL_MAX = 16;
    private static final int CELL_PREVIEW_MIN = 1;
    /** Chunks of margin around the claim when the view fits it. */
    private static final int MARGIN = 3;
    /** How far (in chunks) the view may be moved away from the claim's box. */

    /** The map paper, where no terrain is known. */
    private static final int BACKGROUND = 0xFFD9C9A0;
    private static final int FRAME = 0xFF120F0A;
    private static final int EDGE_SHADOW = 0x90000000;
    private static final int GRID = 0x18FFFFFF;
    private static final int OUTLINE = 0xFF000000;
    private static final int CENTRE_MARK = 0xFFFFFFFF;
    private static final int DESK_MARK = 0xFFE8A33A;
    private static final int PLAYER_MARK = 0xFF58B8FF;
    private static final int LOCK_MARK = 0xFFE6E0D0;
    private static final int CLAIM_FILL = 0x663FA34D;
    private static final int RELEASE_FILL = 0x66D0473A;

    private final Font font;
    private MapTerrain terrain;
    private final MapProjection bounds;
    private final MapTiles.Range boundChunks;
    private final LandInfo info;
    private final LandSelection selection;
    private final ChunkPos centre;
    private final ChunkPos player;
    private final Runnable callback;
    private final boolean interactive;

    private final Set<ChunkPos> own;
    private final List<LandGeometry.Edge> paddingEdges;
    private final List<ChunkPos> blockedOwn = new ArrayList<>();
    private final List<LandGeometry.Edge> edges;
    private final Map<ChunkPos, Integer> neighbourAt = new HashMap<>();
    private final int[] neighbourColour;
    private final List<List<LandGeometry.Edge>> neighbourEdges = new ArrayList<>();
    private final int minX;
    private final int minZ;
    private final int maxX;
    private final int maxZ;

    /** Pixel size of a chunk and the screen offset (from the inner top-left) of the top-left corner of chunk (baseX, baseZ). */
    private int cell;
    private int baseX;
    private int baseZ;
    private int offX;
    private int offZ;
    private boolean laidOut;

    private Paint paint;
    private ChunkPos lastChunk;
    private boolean panning;
    private final LandView view;
    private int ix;
    private int iy;
    private int iw;
    private int ih;

    private LandMapWidget(
            int x, int y, int w, int h, Font font, LandInfo info, LandSelection selection, ChunkPos centre, ChunkPos player,
            Runnable callback, boolean interactive, LandView view) {
        super(x, y, w, h, Component.translatable(K + "title"));
        this.font = font;
        this.info = info;
        this.selection = selection;
        this.centre = centre;
        this.player = player;
        this.callback = callback;
        this.interactive = interactive;
        this.view = view;
        this.own = interactive ? selection.own() : ownOf(info);
        Set<ChunkPos> withRing = new HashSet<>(own);
        withRing.addAll(LandGeometry.padding(own));
        this.paddingEdges = LandGeometry.outline(withRing);
        this.edges = LandGeometry.outline(own);
        for (long l : info.blockedChunks()) blockedOwn.add(ChunkPos.unpack(l));
        this.neighbourColour = new int[info.neighbours().size()];
        int box0 = centre.x(), box1 = centre.x(), box2 = centre.z(), box3 = centre.z();
        for (ChunkPos c : own) {
            box0 = Math.min(box0, c.x());
            box1 = Math.max(box1, c.x());
            box2 = Math.min(box2, c.z());
            box3 = Math.max(box3, c.z());
        }
        this.minX = box0;
        this.maxX = box1;
        this.minZ = box2;
        int reach = Math.max(Math.max(Math.abs(box0 - centre.x()), Math.abs(box1 - centre.x())), Math.max(Math.abs(box2 - centre.z()), Math.abs(box3 - centre.z())));
        this.bounds = MapProjection.bounded(centre.x() * 16, centre.z() * 16, (reach + 1) * 16);
        this.boundChunks = MapTiles.boundsChunks(bounds);
        this.maxZ = box3;
        for (int i = 0; i < info.neighbours().size(); i++) {
            NeighbourLand n = info.neighbours().get(i);
            neighbourColour[i] = colourOf(n.name());
            Set<ChunkPos> theirs = new HashSet<>();
            for (long l : n.chunks()) theirs.add(ChunkPos.unpack(l));
            for (ChunkPos c : theirs) neighbourAt.put(c, i);
            neighbourEdges.add(LandGeometry.outline(theirs));
        }
        if (interactive && view.laidOut) {
            cell = view.cell;
            baseX = view.baseX;
            baseZ = view.baseZ;
            offX = view.offX;
            offZ = view.offZ;
            laidOut = true;
            paint = view.paint;
            lastChunk = view.lastChunk;
            panning = view.panning;
        }
    }

    /**
     * The map of the Land page.
     *
     * @param selection what is marked; a read-only viewer gets a selection with {@code editable == false}
     * @param player    the chunk the player stands in (marked on the map), or the centre when unknown
     * @param onChange  called after every change of the marks (refresh counts and buttons); may be null
     */
    public static LandMapWidget interactive(
            int x, int y, int w, int h, Font font, LandInfo info, LandSelection selection, ChunkPos player, Runnable onChange) {
        return interactive(x, y, w, h, font, info, selection, player, onChange, new LandView());
    }

    /** As above; the view (zoom, position, drag in progress) is read from and written to {@code view}, so a rebuilt page keeps it. */
    public static LandMapWidget interactive(
            int x, int y, int w, int h, Font font, LandInfo info, LandSelection selection, ChunkPos player, Runnable onChange,
            LandView view) {
        return new LandMapWidget(x, y, w, h, font, info, selection, selection.centre(), player, onChange, true, view);
    }

    /**
     * A small, non-interactive map of the whole claim for the home page. No selection, no tooltip, no zoom. A left click calls
     * {@code onClick} (may be null), e.g. to open the Land page.
     */
    public static LandMapWidget preview(
            int x, int y, int w, int h, Font font, LandInfo info, ChunkPos centre, ChunkPos player, Runnable onClick) {
        return new LandMapWidget(x, y, w, h, font, info, null, centre, player, onClick, false, new LandView());
    }

    /** Draws this terrain behind the chunks (one terrain object per screen). */
    public LandMapWidget terrain(MapTerrain terrain) {
        this.terrain = terrain;
        return this;
    }

    private static Set<ChunkPos> ownOf(LandInfo info) {
        Set<ChunkPos> s = new java.util.HashSet<>();
        info.chunks().forEach(l -> s.add(ChunkPos.unpack(l)));
        return s;
    }

    private static int colourOf(String name) {
        float hue = (name.hashCode() & 0x7FFFFFFF) % 360 / 360.0F;
        return 0x50000000 | Mth.hsvToRgb(hue, 0.4F, 0.8F);
    }

    /** Fits the view to the claim again and drops the zoom. Interactive: also called once by the first draw. */
    public void recentre() {
        laidOut = false;
    }

    /** The map's current pixel size per chunk (after the first draw). */
    public int cellSize() {
        return cell;
    }

    // ---- layout

    private void layout() {
        ix = getX() + 1;
        iy = getY() + 1;
        iw = width - 2;
        ih = height - 2;
        if (laidOut) return;
        laidOut = true;
        int margin = interactive ? MARGIN : 1;
        int cols = maxX - minX + 1 + 2 * margin;
        int rows = maxZ - minZ + 1 + 2 * margin;
        int fit = Math.min(iw / cols, ih / rows);
        cell = Math.clamp(fit, interactive ? CELL_MIN : CELL_PREVIEW_MIN, CELL_MAX);
        baseX = minX;
        baseZ = minZ;
        offX = (iw - (maxX - minX + 1) * cell) / 2;
        offZ = (ih - (maxZ - minZ + 1) * cell) / 2;
        save();
    }

    private int sx(int chunkX) {
        return ix + offX + (chunkX - baseX) * cell;
    }

    private int sz(int chunkZ) {
        return iy + offZ + (chunkZ - baseZ) * cell;
    }

    private ChunkPos chunkAt(double mx, double my) {
        return new ChunkPos(baseX + Math.floorDiv((int) Math.floor(mx) - ix - offX, cell), baseZ + Math.floorDiv((int) Math.floor(my) - iy - offZ, cell));
    }

    private boolean inside(double mx, double my) {
        return laidOut && mx >= ix && my >= iy && mx < ix + iw && my < iy + ih;
    }

    // ---- drawing

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        layout();
        int x = getX();
        int y = getY();
        g.fill(x, y, x + width, y + height, FRAME);
        g.fill(ix, iy, ix + iw, iy + ih, BACKGROUND);
        drawTerrain(g);
        g.enableScissor(ix, iy, ix + iw, iy + ih);
        int c0x = baseX + Math.floorDiv(-offX, cell);
        int c0z = baseZ + Math.floorDiv(-offZ, cell);
        int c1x = c0x + iw / cell + 1;
        int c1z = c0z + ih / cell + 1;

        if (cell >= 8) drawGrid(g, c0x, c0z, c1x, c1z);
        for (var e : neighbourAt.entrySet()) {
            ChunkPos c = e.getKey();
            if (visible(c, c0x, c0z, c1x, c1z)) fillChunk(g, c, neighbourColour[e.getValue()]);
        }
        for (int i = 0; i < neighbourEdges.size(); i++) {
            for (var edge : neighbourEdges.get(i)) {
                if (visible(edge.chunk(), c0x, c0z, c1x, c1z)) edgeLine(g, edge, 0xFF000000 | neighbourColour[i]);
            }
        }
        for (var edge : paddingEdges) {
            ChunkPos c = edge.chunk();
            if (visible(c, c0x, c0z, c1x, c1z)) edgeLine(g, edge, Theme.LAND_PADDING);
        }
        for (var edge : edges) {
            ChunkPos c = edge.chunk();
            if (visible(c, c0x, c0z, c1x, c1z)) edgeLine(g, edge, Theme.LAND_LINE);
        }
        if (interactive) {
            for (ChunkPos c : selection.claimMarks()) {
                if (visible(c, c0x, c0z, c1x, c1z)) markChunk(g, c, CLAIM_FILL, Theme.LAND_CLAIM);
            }
            for (ChunkPos c : selection.releaseMarks()) {
                if (visible(c, c0x, c0z, c1x, c1z)) markChunk(g, c, RELEASE_FILL, Theme.LAND_RELEASE);
            }
            for (ChunkPos c : blockedOwn) {
                if (visible(c, c0x, c0z, c1x, c1z) && own.contains(c)) lock(g, c);
            }
        }
        markers(g);
        g.disableScissor();
        if (interactive && isHovered()) tooltip(g);
    }

    /** The terrain for the shown square of blocks, composed by {@link MapTerrain} only when the view or a tile changed. */
    private void drawTerrain(GuiGraphicsExtractor g) {
        var level = Minecraft.getInstance().level;
        if (terrain == null || level == null) return;
        int minBlockX = baseX * 16 + Math.floorDiv(-offX * 16, cell);
        int minBlockZ = baseZ * 16 + Math.floorDiv(-offZ * 16, cell);
        int span = Math.max(1, (Math.max(iw, ih) * 16 + cell - 1) / cell);
        terrain.update(level, bounds, minBlockX, minBlockZ, span);
        int regionW = Math.max(1, (int) Math.round(iw * 16.0 / cell / span * MapTiles.TEX));
        int regionH = Math.max(1, (int) Math.round(ih * 16.0 / cell / span * MapTiles.TEX));
        g.blit(GuiPipeline.TEXTURED, MapTexture.ID, ix, iy, 0.0F, 0.0F, iw, ih, regionW, regionH, MapTiles.TEX, MapTiles.TEX);
    }

    private static boolean visible(ChunkPos c, int c0x, int c0z, int c1x, int c1z) {
        return c.x() >= c0x && c.x() <= c1x && c.z() >= c0z && c.z() <= c1z;
    }

    private void drawGrid(GuiGraphicsExtractor g, int c0x, int c0z, int c1x, int c1z) {
        for (int cx = c0x; cx <= c1x + 1; cx++) g.fill(sx(cx), iy, sx(cx) + 1, iy + ih, GRID);
        for (int cz = c0z; cz <= c1z + 1; cz++) g.fill(ix, sz(cz), ix + iw, sz(cz) + 1, GRID);
    }

    private void fillChunk(GuiGraphicsExtractor g, ChunkPos c, int colour) {
        int x0 = sx(c.x());
        int z0 = sz(c.z());
        g.fill(x0, z0, x0 + cell, z0 + cell, colour);
    }

    /** A border line inside the chunk's edge, with a thin dark line beside it so it stands out on any terrain. */
    private void edgeLine(GuiGraphicsExtractor g, LandGeometry.Edge e, int colour) {
        int t = cell >= 8 ? 2 : 1;
        if (cell >= 6) edgeBar(g, e, t + 1, EDGE_SHADOW);
        edgeBar(g, e, t, colour);
    }

    private void edgeBar(GuiGraphicsExtractor g, LandGeometry.Edge e, int t, int colour) {
        int x0 = sx(e.chunk().x());
        int z0 = sz(e.chunk().z());
        switch (e.side()) {
            case NORTH -> g.fill(x0, z0, x0 + cell, z0 + t, colour);
            case SOUTH -> g.fill(x0, z0 + cell - t, x0 + cell, z0 + cell, colour);
            case WEST -> g.fill(x0, z0, x0 + t, z0 + cell, colour);
            case EAST -> g.fill(x0 + cell - t, z0, x0 + cell, z0 + cell, colour);
        }
    }

    /** A marked chunk: tinted fill and a 1 px frame in the mark's colour. */
    private void markChunk(GuiGraphicsExtractor g, ChunkPos c, int fill, int line) {
        int x0 = sx(c.x());
        int z0 = sz(c.z());
        g.fill(x0, z0, x0 + cell, z0 + cell, fill);
        g.fill(x0, z0, x0 + cell, z0 + 1, line);
        g.fill(x0, z0 + cell - 1, x0 + cell, z0 + cell, line);
        g.fill(x0, z0, x0 + 1, z0 + cell, line);
        g.fill(x0 + cell - 1, z0, x0 + cell, z0 + cell, line);
    }

    /** Padlock on an own chunk that cannot be released because something lies in it. */
    private void lock(GuiGraphicsExtractor g, ChunkPos c) {
        if (selection.lock(c) != Lock.BLOCKED) return;
        int x0 = sx(c.x());
        int z0 = sz(c.z());
        if (cell < 8) {
            int m = cell / 2;
            g.fill(x0 + m - 1, z0 + m - 1, x0 + m + 1, z0 + m + 1, LOCK_MARK);
            return;
        }
        int bx = x0 + cell / 2 - 2;
        int bz = z0 + cell / 2 - 1;
        g.fill(bx - 1, bz - 1, bx + 5, bz + 4, OUTLINE);
        g.fill(bx, bz, bx + 4, bz + 3, LOCK_MARK);
        g.fill(bx, bz - 3, bx + 4, bz - 1, OUTLINE);
        g.fill(bx + 1, bz - 2, bx + 3, bz - 1, LOCK_MARK);
    }

    private void markers(GuiGraphicsExtractor g) {
        int size = Math.clamp(cell / 2, 2, 5);
        boolean small = cell < 8;
        // centre: a cross in the middle of the chunk
        int x0 = sx(centre.x());
        int z0 = sz(centre.z());
        int mid = cell / 2;
        int arm = Math.max(1, size / 2 + 1);
        if (!small || !centre.equals(player)) {
            g.fill(x0 + mid - arm - 1, z0 + mid - 1, x0 + mid + arm + 2, z0 + mid + 2, OUTLINE);
            g.fill(x0 + mid - 1, z0 + mid - arm - 1, x0 + mid + 2, z0 + mid + arm + 2, OUTLINE);
            g.fill(x0 + mid - arm, z0 + mid, x0 + mid + arm + 1, z0 + mid + 1, CENTRE_MARK);
            g.fill(x0 + mid, z0 + mid - arm, x0 + mid + 1, z0 + mid + arm + 1, CENTRE_MARK);
        }
        // desk: amber square, top left
        {
            ChunkPos desk = deskChunk();
            int dx = sx(desk.x()) + 1;
            int dz = sz(desk.z()) + 1;
            if (!small) {
                g.fill(dx - 1, dz - 1, dx + size + 1, dz + size + 1, OUTLINE);
                g.fill(dx, dz, dx + size, dz + size, DESK_MARK);
            } else if (!desk.equals(centre) && !desk.equals(player)) {
                g.fill(dx, dz, dx + 2, dz + 2, DESK_MARK);
            }
        }
        // player: blue dot, bottom right
        int px = sx(player.x()) + cell - size - 1;
        int pz = sz(player.z()) + cell - size - 1;
        if (small) {
            px = sx(player.x()) + (cell - 2) / 2;
            pz = sz(player.z()) + (cell - 2) / 2;
            g.fill(px - 1, pz - 1, px + 3, pz + 3, OUTLINE);
            g.fill(px, pz, px + 2, pz + 2, PLAYER_MARK);
        } else {
            g.fill(px - 1, pz - 1, px + size + 1, pz + size + 1, OUTLINE);
            g.fill(px, pz, px + size, pz + size, PLAYER_MARK);
        }
    }

    private ChunkPos deskChunk() {
        return ChunkPos.unpack(info.deskChunk());
    }

    // ---- tooltip

    private void tooltip(GuiGraphicsExtractor g) {
        int mx = g.mouseX();
        int my = g.mouseY();
        if (!inside(mx, my) || paint != null || panning) return;
        ChunkPos c = chunkAt(mx, my);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(K + "tip.chunk", c.x(), c.z()).withStyle(ChatFormatting.GRAY));
        Kind kind = selection.kind(c);
        switch (kind) {
            case OWN -> lines.add(Component.translatable(K + "tip.own"));
            case FREE -> lines.add(Component.translatable(K + "tip.free"));
            case NEIGHBOUR -> lines.add(Component.translatable(K + "tip.neighbour", neighbourName(c)));
            case NEIGHBOUR_PADDING -> lines.add(Component.translatable(K + "tip.too_close", neighbourName(c)));
        }
        if (c.equals(player)) lines.add(Component.translatable(K + "tip.you").withStyle(ChatFormatting.AQUA));
        switch (selection.lock(c)) {
            case CENTRE -> lines.add(Component.translatable(K + "tip.centre").withStyle(ChatFormatting.GOLD));
            case DESK -> lines.add(Component.translatable(K + "tip.desk").withStyle(ChatFormatting.GOLD));
            case BLOCKED -> lines.add(Component.translatable(K + "tip.blocked").withStyle(ChatFormatting.GOLD));
            case NONE -> {}
        }
        if (c.equals(centre) && selection.lock(c) != Lock.CENTRE) lines.add(Component.translatable(K + "tip.centre").withStyle(ChatFormatting.GOLD));
        Mark mark = selection.mark(c);
        if (mark == Mark.CLAIM) lines.add(Component.translatable(K + "tip.claim").withStyle(ChatFormatting.GREEN));
        if (mark == Mark.RELEASE) lines.add(Component.translatable(K + "tip.release").withStyle(ChatFormatting.RED));
        if (selection.editable()) {
            if (kind == Kind.FREE && !selection.inReach(c)) {
                lines.add(Component.translatable(K + "tip.far", Limits.LAND_BATCH_REACH).withStyle(ChatFormatting.GOLD));
            } else if (kind == Kind.FREE && mark == Mark.NONE && !selection.adjacent(c)) {
                lines.add(Component.translatable(K + "tip.not_adjacent").withStyle(ChatFormatting.GOLD));
            } else if (mark == Mark.NONE && selection.full() && (selection.claimable(c) || selection.releasable(c))) {
                lines.add(Component.translatable(K + "tip.full", Limits.LAND_BATCH).withStyle(ChatFormatting.GOLD));
            } else if (mark != Mark.NONE || selection.claimable(c) || selection.releasable(c)) {
                lines.add(Component.translatable(K + "tip.mark").withStyle(ChatFormatting.GRAY));
            }
        }
        lines.add(Component.translatable(K + "tip.zoom").withStyle(ChatFormatting.GRAY));
        g.setTooltipForNextFrame(font, lines, Optional.empty(), mx, my);
    }

    /** Name of the settlement that owns the chunk, or whose land it borders. */
    private String neighbourName(ChunkPos c) {
        Integer i = neighbourAt.get(c);
        for (int dx = -1; dx <= 1 && i == null; dx++) {
            for (int dz = -1; dz <= 1 && i == null; dz++) i = neighbourAt.get(new ChunkPos(c.x() + dx, c.z() + dz));
        }
        return i == null ? "" : info.neighbours().get(i).name();
    }

    // ---- input

    @Override
    protected boolean isValidClickButton(MouseButtonInfo button) {
        return button.isLeftMouse() || (interactive && (button.isRightMouse() || button.isMiddleMouse()));
    }

    @Override
    public boolean isMouseOver(double mx, double my) {
        return super.isMouseOver(mx, my) && inside(mx, my);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (!interactive) {
            if (callback != null) callback.run();
            return;
        }
        if (!event.isLeftMouse()) {
            panning = true;
            save();
            return;
        }
        ChunkPos c = chunkAt(event.x(), event.y());
        Optional<Paint> p = selection.begin(c);
        paint = p.orElse(null);
        lastChunk = c;
        if (p.isPresent() && selection.paint(p.get(), c)) changed();
        save();
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dz) {
        if (!interactive) return;
        if (panning) {
            offX += (int) Math.round(dx);
            offZ += (int) Math.round(dz);
            clampPan();
            save();
            return;
        }
        if (paint == null) return;
        if (!inside(event.x(), event.y())) {
            lastChunk = null;
            save();
            return;
        }
        ChunkPos c = chunkAt(event.x(), event.y());
        if (c.equals(lastChunk)) return;
        boolean marked = lastChunk == null ? selection.paint(paint, c) : selection.paintLine(paint, lastChunk, c);
        if (marked) changed();
        lastChunk = c;
        save();
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        paint = null;
        panning = false;
        lastChunk = null;
        save();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (!interactive || scrollY == 0 || !isMouseOver(mx, my)) return false;
        if (paint != null || panning) return true;
        int next = Math.clamp(cell + (scrollY > 0 ? 1 : -1), CELL_MIN, CELL_MAX);
        if (next == cell) return true;
        // keep the chunk under the mouse where it is
        ChunkPos at = chunkAt(mx, my);
        int fx = (int) Math.floor(mx) - sx(at.x());
        int fz = (int) Math.floor(my) - sz(at.z());
        int rx = fx * next / cell;
        int rz = fz * next / cell;
        cell = next;
        offX = (int) Math.floor(mx) - ix - (at.x() - baseX) * cell - rx;
        offZ = (int) Math.floor(my) - iy - (at.z() - baseZ) * cell - rz;
        clampPan();
        save();
        return true;
    }

    /**
     * The view never leaves the bounds of the map (2048 x 2048 blocks around the centre, more when the claim reaches
     * farther). A map wider than the bounds is centred.
     */
    private void clampPan() {
        offX += clampAxis(offX + (boundChunks.minX() - baseX) * cell, (boundChunks.maxX() - boundChunks.minX() + 1) * cell, iw);
        offZ += clampAxis(offZ + (boundChunks.minZ() - baseZ) * cell, (boundChunks.maxZ() - boundChunks.minZ() + 1) * cell, ih);
    }

    /** The shift that brings a bounds strip starting at {@code start} (px from the widget edge) of {@code length} into a view of {@code view} px. */
    static int clampAxis(int start, int length, int view) {
        if (length <= view) return (view - length) / 2 - start;
        if (start > 0) return -start;
        if (start + length < view) return view - (start + length);
        return 0;
    }

    /** Writes the view back, so the next widget (after a page rebuild) continues from here. */
    private void save() {
        if (!interactive) return;
        view.cell = cell;
        view.baseX = baseX;
        view.baseZ = baseZ;
        view.offX = offX;
        view.offZ = offZ;
        view.laidOut = laidOut;
        view.paint = paint;
        view.lastChunk = lastChunk;
        view.panning = panning;
    }

    private void changed() {
        if (callback != null) callback.run();
    }

    @Override
    public void playDownSound(SoundManager soundManager) {}

    @Override
    public ComponentPath nextFocusPath(FocusNavigationEvent navigationEvent) {
        return null;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
