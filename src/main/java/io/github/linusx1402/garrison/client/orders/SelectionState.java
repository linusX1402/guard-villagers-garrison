package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.RectArea;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * What the player is drawing right now: mode, the pending first corner or centre, radius and the height margins.
 * Plain Java without Minecraft client classes, so it is unit tested. The server decides what is allowed; this
 * only keeps the numbers inside sane bounds.
 */
public final class SelectionState {
    public static final int DEFAULT_BELOW = 2;
    public static final int DEFAULT_ABOVE = 6;
    public static final int DEFAULT_RADIUS = 8;
    public static final int MIN_RADIUS = 1;
    public static final int MAX_RADIUS = Limits.CIRCLE_RADIUS;
    /** Margins stay between 0 and the height limit, so the area always contains the selected blocks. */
    public static final int MIN_MARGIN = 0;
    public static final int MAX_MARGIN = Limits.SHAPE_HEIGHT;

    /** What the selection belongs to; any change of it cancels a pending selection. */
    public record Context(@Nullable UUID territory, String dimension, int slot, boolean offHand) {}

    private OrdersMode mode = OrdersMode.RECTANGLE;
    private boolean pending;
    private int anchorX;
    private int anchorY;
    private int anchorZ;
    private int radius = DEFAULT_RADIUS;
    private int below = DEFAULT_BELOW;
    private int above = DEFAULT_ABOVE;
    private @Nullable Context context;

    public OrdersMode mode() {
        return mode;
    }

    public boolean pending() {
        return pending;
    }

    public int anchorX() {
        return anchorX;
    }

    public int anchorY() {
        return anchorY;
    }

    public int anchorZ() {
        return anchorZ;
    }

    public int radius() {
        return radius;
    }

    /** Blocks below the lowest selected block. */
    public int below() {
        return below;
    }

    /** Blocks above the highest selected block. */
    public int above() {
        return above;
    }

    /** Cycles the mode; a pending selection is cancelled. */
    public void cycleMode(int steps) {
        setMode(mode.step(steps));
    }

    /** M4-S3: cycles over the modes available for the selection (no patrol for a camp). */
    public void cycleMode(int steps, boolean camp) {
        setMode(mode.step(steps, camp));
    }

    /** M4-S3: leaves a mode that is not available for the selection (patrol, once the camp is selected). */
    public void ensureAvailable(boolean camp) {
        setMode(mode.available(camp));
    }

    /** Something belongs to the current context: a pending area, a route selection or a remembered guard. */
    public boolean busy(long now) {
        return pending || routeId != null || guard(now) != null;
    }

    public void setMode(OrdersMode next) {
        if (next != mode) clearAll();
        mode = next;
    }

    /** Starts a rectangle or circle at the block; other modes have nothing to start. */
    public boolean begin(int x, int y, int z) {
        if (!mode.drawsArea() || pending) return false;
        anchorX = x;
        anchorY = y;
        anchorZ = z;
        pending = true;
        return true;
    }

    /** Drops a pending selection; true when there was one. */
    public boolean cancel() {
        boolean was = pending;
        pending = false;
        return was;
    }

    public void adjustRadius(int delta) {
        radius = Math.clamp((long) radius + delta, MIN_RADIUS, MAX_RADIUS);
    }

    /**
     * Scrolling up moves the chosen edge up: the top edge by default, the bottom edge when {@code bottom}. An edge that
     * is already at the picked blocks (margin 0) pushes on into the opposite margin, so the height key alone shrinks a
     * selection all the way down to the picked blocks (1 block high for a one-block pick) without the sneak modifier.
     */
    public void adjustHeight(int delta, boolean bottom) {
        if (bottom) {
            long next = (long) below - delta;
            below = Math.clamp(next, MIN_MARGIN, MAX_MARGIN);
            if (next < MIN_MARGIN) above = Math.clamp((long) above + next, MIN_MARGIN, MAX_MARGIN);
        } else {
            long next = (long) above + delta;
            above = Math.clamp(next, MIN_MARGIN, MAX_MARGIN);
            if (next < MIN_MARGIN) below = Math.clamp((long) below + next, MIN_MARGIN, MAX_MARGIN);
        }
    }

    /**
     * Tells the state what it currently belongs to. A null context (no orders scroll in hand, no territory, no rank) or a
     * different one cancels a pending selection. Returns true when something was cancelled.
     */
    public boolean updateContext(@Nullable Context next) {
        boolean changed = next == null ? context != null : !next.equals(context);
        context = next;
        return changed && clearAll();
    }

    // ---- patrol route selection and the remembered guard ------------------------------------------------------

    /** How long a right-clicked guard waits for a route point to be clicked. */
    public static final int GUARD_TICKS = 600;

    private @Nullable UUID routeId;
    private int pointX;
    private int pointY;
    private int pointZ;
    private @Nullable UUID guard;
    private long guardUntil;

    /** The selected route, or null. Together with {@link #pointX()}.. it names the selected point. */
    public @Nullable UUID routeId() {
        return routeId;
    }

    public int pointX() {
        return pointX;
    }

    public int pointY() {
        return pointY;
    }

    public int pointZ() {
        return pointZ;
    }

    public boolean hasRouteSelection() {
        return routeId != null;
    }

    public boolean isSelected(UUID route, int x, int y, int z) {
        return route.equals(routeId) && x == pointX && y == pointY && z == pointZ;
    }

    public void selectPoint(UUID route, int x, int y, int z) {
        routeId = route;
        pointX = x;
        pointY = y;
        pointZ = z;
    }

    /** Drops the selected point; true when there was one. */
    public boolean clearRouteSelection() {
        boolean was = routeId != null;
        routeId = null;
        return was;
    }

    /** Remembers a guard for {@link #GUARD_TICKS} ticks counted from {@code now}. */
    public void rememberGuard(UUID id, long now) {
        guard = id;
        guardUntil = now + GUARD_TICKS;
    }

    /** The remembered guard while it has not expired; an expired one is forgotten. */
    public @Nullable UUID guard(long now) {
        if (guard != null && now >= guardUntil) guard = null;
        return guard;
    }

    public boolean forgetGuard() {
        boolean was = guard != null;
        guard = null;
        return was;
    }

    /** Drops everything that belongs to the held scroll's context: a pending area, the route selection, the guard. */
    public boolean clearAll() {
        boolean a = cancel();
        boolean b = clearRouteSelection();
        boolean c = forgetGuard();
        return a || b || c;
    }

    /** The shape the current mode would produce at the target block; a one-block cursor before the first click. */
    public @Nullable Area areaAt(int tx, int ty, int tz) {
        return switch (mode) {
            case RECTANGLE -> pending ? rect(anchorX, anchorY, anchorZ, tx, ty, tz) : rect(tx, ty, tz, tx, ty, tz);
            case CIRCLE -> pending ? circle(anchorX, anchorY, anchorZ) : circle(tx, ty, tz);
            default -> null;
        };
    }

    /** Corners in any order are normalised by {@link RectArea}; the height spans the selected blocks plus margins. */
    public RectArea rect(int x1, int y1, int z1, int x2, int y2, int z2) {
        return RectArea.of(x1, Math.min(y1, y2) - below, z1, x2, Math.max(y1, y2) + above, z2);
    }

    public CircleArea circle(int cx, int cy, int cz) {
        return CircleArea.of(cx, cz, radius, cy - below, cy + above);
    }
}
