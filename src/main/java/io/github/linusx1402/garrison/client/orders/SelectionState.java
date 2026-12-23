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

    public void setMode(OrdersMode next) {
        if (next != mode) cancel();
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

    /** Scrolling up moves the chosen edge up: the top edge by default, the bottom edge when {@code bottom}. */
    public void adjustHeight(int delta, boolean bottom) {
        if (bottom) {
            below = Math.clamp((long) below - delta, MIN_MARGIN, MAX_MARGIN);
        } else {
            above = Math.clamp((long) above + delta, MIN_MARGIN, MAX_MARGIN);
        }
    }

    /**
     * Tells the state what it currently belongs to. A null context (no orders scroll in hand, no territory, no rank) or a
     * different one cancels a pending selection. Returns true when something was cancelled.
     */
    public boolean updateContext(@Nullable Context next) {
        boolean changed = next == null ? context != null : !next.equals(context);
        context = next;
        return changed && cancel();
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
