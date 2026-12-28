package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.config.LiveConfig;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.ShapeReach;
import io.github.linusx1402.garrison.network.ClientCache;
import io.github.linusx1402.garrison.model.Territory;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Builds and caches the preview geometry. Territory scenes are rebuilt when the territory changes, or at most every
 * {@link #REBUILD_TICKS} ticks when the standable cache moved or the player walked far; the candidate and hover layers
 * are rebuilt when their shape or the cache changes. Only {@link StandableCache} lookups, no block reads.
 */
public final class PreviewScenes {
    public static final PreviewScenes INSTANCE = new PreviewScenes();

    /** Cells drawn per frame; past this a territory falls back to block-aligned shape outlines. */
    static final int FRAME_CELLS = 60_000;
    static final int REBUILD_TICKS = 10;
    private static final double MOVE_REBUILD = 16;

    private record Territorial(Territory territory, boolean active, boolean camp, long generation, long builtAt, double bx, double bz,
                               Scene full, Scene light, int cells) {}

    private record Layer(Object key, long generation, Scene scene) {}

    private final Map<UUID, Territorial> territories = new HashMap<>();
    private @Nullable Layer candidate;
    private @Nullable Layer hover;

    private PreviewScenes() {}

    /** Areas in scan priority order: the candidate, the active territory, then the others. */
    static List<Area> scanOrder(@Nullable Area candidate, Territory active, List<Territory> all) {
        List<Area> out = new ArrayList<>();
        if (candidate != null) out.add(candidate);
        for (AreaEntry e : active.areas()) out.add(e.area());
        for (Territory t : all) {
            if (t.id().equals(active.id())) continue;
            for (AreaEntry e : t.areas()) out.add(e.area());
        }
        return out;
    }

    /** Distance from the reach edge within which the settlement's edge ring shows. */
    static final double EDGE_SHOW = 16;

    /** True when the player, or the candidate area's farthest point, is within {@link #EDGE_SHOW} of the reach edge. */
    static boolean nearReachEdge(BlockPos centre, int reach, @Nullable Area candidate, double px, double pz) {
        if (reach <= 0) return false;
        double d = Math.hypot(px - (centre.getX() + 0.5), pz - (centre.getZ() + 0.5));
        if (Math.abs(d - reach) <= EDGE_SHOW) return true;
        return candidate != null && ShapeReach.farthest(candidate, centre.getX(), centre.getZ()) >= reach - EDGE_SHOW;
    }

    /** Which edge rings show: the settlement's own edge (strong, solid) and the outer reach edge (dim, dashed). */
    record Rings(boolean inner, boolean outer) {}

    /**
     * The rings to draw under the nearness rule of {@link #nearReachEdge}. With no inner radius, or one that is not
     * smaller than the outer reach, the two coincide: only the outer ring is considered (and drawn solid by the caller).
     */
    static Rings rings(BlockPos centre, int inner, int reach, @Nullable Area candidate, double px, double pz) {
        boolean outer = nearReachEdge(centre, reach, candidate, px, pz);
        if (inner <= 0 || inner >= reach) return new Rings(false, outer);
        return new Rings(nearReachEdge(centre, inner, candidate, px, pz), outer);
    }

    /** True when the two rings are different edges, so the outer one is drawn dashed. */
    static boolean distinctRings(int inner, int reach) {
        return inner > 0 && inner < reach;
    }

    /** Lang key suffix of the zone the player stands in ("inside" or "outskirts"); null without a settlement edge. */
    static @Nullable String zoneKey(BlockPos centre, int inner, double px, double pz) {
        double d = Math.hypot(px - (centre.getX() + 0.5), pz - (centre.getZ() + 0.5));
        return d <= inner ? "inside" : "outskirts";
    }

    public void reset() {
        territories.clear();
        candidate = null;
        hover = null;
        RingGround.INSTANCE.reset();
    }

    /** Everything for one frame, bottom to top. */
    List<Scene> frame(OrdersClient.Eval eval, SelectionState state, long now, double px, double py, double pz) {
        StandableCache cache = StandableCache.INSTANCE;
        long gen = cache.generation();
        Territory active = eval.held().active();
        List<Scene> out = new ArrayList<>();
        int used = 0;
        territories.keySet().retainAll(eval.held().all().stream().map(Territory::id).toList());
        for (Territory t : eval.held().all()) {
            if (t.id().equals(active.id())) continue;
            used += add(out, t, false, false, used, gen, now, px, py, pz);
        }
        var mcLevel = net.minecraft.client.Minecraft.getInstance().level;
        if (mcLevel != null) RingGround.INSTANCE.prepare(mcLevel, (int) Math.floor(py), mcLevel.getGameTime());
        boolean camp = eval.held().drawsCamp();
        add(out, active, true, camp, used, gen, now, px, py, pz);
        if (camp) {
            Scene s = new Scene();
            PreviewBuilder.campCentre(s, eval.held().camp().centre().pos(), eval.held().campInfo().maxRadius(), px, py, pz);
            out.add(s);
        }

        // A guard is aimed at or selected: nothing of the drawing mode (see GuardPreview).
        if (OrdersClient.INSTANCE.guards.hidesMode()) return out;
        if (!camp) {
            ClientCache.orders().frame().ifPresent(f -> {
                int inner = LiveConfig.get(GarrisonConfig.SETTLEMENT_RADIUS);
                Rings rings = rings(f.centre(), inner, f.shapeReach(), eval.area(), px, pz);
                boolean two = distinctRings(inner, f.shapeReach());
                if (rings.outer()) {
                    Scene s = new Scene();
                    int colour = two ? (PreviewBuilder.LIMIT & 0x00FFFFFF) | 0x90000000 : PreviewBuilder.LIMIT;
                    PreviewBuilder.limitRing(s, f.centre().getX(), f.centre().getZ(), f.shapeReach(), RingGround.INSTANCE, py, colour, two, px, pz);
                    out.add(s);
                }
                if (rings.inner()) {
                    Scene s = new Scene();
                    PreviewBuilder.limitRing(s, f.centre().getX(), f.centre().getZ(), inner, RingGround.INSTANCE, py, PreviewBuilder.BRIGHT, px, pz);
                    out.add(s);
                }
            });
        }

        OrdersClient.SelectedPoint selected = OrdersClient.INSTANCE.selectedPoint(active);
        if (selected != null) {
            // The selected route over its normal look, brighter, with the selected point in blue.
            Scene s = new Scene();
            PreviewBuilder.route(s, selected.route(), PreviewBuilder.BRIGHT, PreviewBuilder.BRIGHT_FILL, px, py, pz);
            PreviewBuilder.point(s, selected.pos(), PreviewBuilder.BLUE, PreviewBuilder.BLUE_FILL);
            out.add(s);
        }

        boolean bad = eval.invalid().isPresent();
        int line = bad ? PreviewBuilder.RED : PreviewBuilder.YELLOW;
        int fill = bad ? PreviewBuilder.RED_FILL : PreviewBuilder.YELLOW_FILL;
        switch (state.mode()) {
            case RECTANGLE, CIRCLE -> {
                if (eval.area() != null) out.add(candidateScene(eval.area(), bad, line, fill, gen));
                if (state.pending()) {
                    Scene s = new Scene();
                    PreviewBuilder.marker(s, state.anchorX(), state.anchorY(), state.anchorZ(), PreviewBuilder.BLUE, PreviewBuilder.BLUE_FILL);
                    out.add(s);
                } else if (state.mode() == OrdersMode.CIRCLE && eval.hit() != null) {
                    BlockPos b = eval.hit().getBlockPos();
                    Scene s = new Scene();
                    PreviewBuilder.marker(s, b.getX(), b.getY(), b.getZ(), PreviewBuilder.BLUE, PreviewBuilder.BLUE_FILL);
                    out.add(s);
                }
            }
            case POST -> {
                if (eval.spot() != null) {
                    Scene s = new Scene();
                    PreviewBuilder.post(s, eval.spot(), line, fill);
                    out.add(s);
                }
            }
            case PATROL -> {
                Scene s = new Scene();
                if (eval.point() != null) {
                    PreviewBuilder.point(s, eval.point().pos(), PreviewBuilder.HIGHLIGHT, PreviewBuilder.HIGHLIGHT_FILL);
                    out.add(s);
                } else if (eval.spot() != null) {
                    OrdersClient.SelectedPoint sel = OrdersClient.INSTANCE.selectedPoint(active);
                    if (sel == null) {
                        PreviewBuilder.point(s, eval.spot(), line, fill);
                    } else {
                        var pts = sel.route().points();
                        PreviewBuilder.insertion(s, sel.pos(), eval.spot(), sel.index() + 1 < pts.size() ? pts.get(sel.index() + 1) : null, line, fill);
                    }
                    out.add(s);
                }
            }
            case REMOVE -> {
                Removal removal = eval.removal();
                Scene s = new Scene();
                if (removal instanceof Removal.OfRoute r) {
                    for (PatrolRoute route : active.routes()) {
                        if (route.id().equals(r.route())) {
                            PreviewBuilder.route(s, route, PreviewBuilder.HIGHLIGHT, PreviewBuilder.HIGHLIGHT_FILL, px, py, pz);
                        }
                    }
                    out.add(s);
                } else if (removal instanceof Removal.OfArea a) {
                    out.add(hoverScene(List.of(a.entry().area()), gen));
                } else if (removal instanceof Removal.OfPost p) {
                    PreviewBuilder.post(s, p.post().pos(), PreviewBuilder.HIGHLIGHT, PreviewBuilder.HIGHLIGHT_FILL);
                    out.add(s);
                } else if (removal instanceof Removal.OfPatrolPoint p) {
                    PreviewBuilder.point(s, p.pos(), PreviewBuilder.HIGHLIGHT, PreviewBuilder.HIGHLIGHT_FILL);
                    out.add(s);
                }
            }
        }
        return out;
    }

    /** Adds the territory's scene to the frame; returns the cells it spends. */
    private int add(List<Scene> out, Territory t, boolean active, boolean camp, int used, long gen, long now, double px, double py, double pz) {
        Territorial e = territories.get(t.id());
        boolean stale = e == null || e.active != active || e.camp != camp || !(e.territory == t || e.territory.equals(t));
        if (!stale && now - e.builtAt >= REBUILD_TICKS
                && (e.generation != gen || Math.hypot(px - e.bx, pz - e.bz) > MOVE_REBUILD)) {
            stale = true;
        }
        if (stale) {
            e = build(t, active, camp, gen, now, px, py, pz);
            territories.put(t.id(), e);
        }
        if (used + e.cells <= FRAME_CELLS) {
            out.add(e.full);
            return e.cells;
        }
        out.add(e.light);
        return 0;
    }

    private Territorial build(Territory t, boolean active, boolean camp, long gen, long now, double px, double py, double pz) {
        int line = camp ? PreviewBuilder.CAMP : active ? PreviewBuilder.GREEN : PreviewBuilder.DIM;
        int fill = camp ? PreviewBuilder.CAMP_FILL : active ? PreviewBuilder.GREEN_FILL : PreviewBuilder.DIM_FILL;
        int fx = (int) Math.floor(px);
        int fy = (int) Math.floor(py);
        int fz = (int) Math.floor(pz);
        LongOpenHashSet cells = new LongOpenHashSet();
        Scene full = new Scene();
        Scene light = new Scene();
        List<Area> missing = new ArrayList<>();
        boolean tooMany = false;
        for (AreaEntry entry : t.areas()) {
            Area area = entry.area();
            if (area.distance(fx, fy, fz) > PreviewBuilder.DRAW_DISTANCE) continue;
            PreviewBuilder.outline(light, area, line);
            if (tooMany) continue;
            StandableCache.Status status = StandableCache.INSTANCE.cells(area, cells, FRAME_CELLS);
            if (status == StandableCache.Status.TOO_MANY) tooMany = true;
            else if (status == StandableCache.Status.INCOMPLETE) missing.add(area);
        }
        if (tooMany) {
            cells.clear();
            full = light;
        } else {
            CellOutline.draw(cells, StandableCache.INSTANCE::liftOf, full, line, fill, 0);
            for (Area area : missing) PreviewBuilder.outline(full, area, line);
        }
        PreviewBuilder.postsAndRoutes(full, t, line, fill, px, py, pz);
        if (full != light) PreviewBuilder.postsAndRoutes(light, t, line, fill, px, py, pz);
        return new Territorial(t, active, camp, gen, now, px, pz, full, light, cells.size());
    }

    private Scene candidateScene(Area area, boolean bad, int line, int fill, long gen) {
        Object key = List.of(area, bad);
        Layer c = candidate;
        if (c != null && c.generation == gen && Objects.equals(c.key, key)) return c.scene;
        Scene scene = cellsScene(List.of(area), line, fill, 0);
        candidate = new Layer(key, gen, scene);
        return scene;
    }

    Scene hoverScene(List<Area> areas, long gen) {
        Layer h = hover;
        if (h != null && h.generation == gen && Objects.equals(h.key, areas)) return h.scene;
        Scene scene = cellsScene(areas, PreviewBuilder.HIGHLIGHT, PreviewBuilder.HIGHLIGHT_FILL, CellOutline.HOVER_LIFT);
        hover = new Layer(areas, gen, scene);
        return scene;
    }

    private static Scene cellsScene(List<Area> areas, int line, int fill, double lift) {
        Scene scene = new Scene();
        LongOpenHashSet cells = new LongOpenHashSet();
        boolean tooMany = false;
        for (Area area : areas) {
            if (!tooMany) tooMany = StandableCache.INSTANCE.cells(area, cells, FRAME_CELLS) == StandableCache.Status.TOO_MANY;
            PreviewBuilder.outline(scene, area, line);
        }
        if (!tooMany) CellOutline.draw(cells, StandableCache.INSTANCE::liftOf, scene, line, fill, lift);
        return scene;
    }
}
