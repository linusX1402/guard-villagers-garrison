package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.config.LiveConfig;
import io.github.linusx1402.garrison.network.ClientListener;
import io.github.linusx1402.garrison.network.RideBlockersPayload;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/**
 * Client only: the last ride-blocker cells the server sent and whether they are drawn. Time (game ticks) and the dimension
 * are passed in, so the logic runs without a client in tests. One shape's cells at a time: a new non-empty payload replaces the
 * old data and restarts the timer; an empty payload clears the data when it is for the same territory and shape.
 */
public final class RideBlockersState implements ClientListener {
    public static final RideBlockersState INSTANCE = new RideBlockersState();
    /** A payload that arrives this soon after "expectShow" (a scroll order or a check request) turns the highlight on by itself. */
    static final long EXPECT_TICKS = 100;
    /** What the screens' button does: not offered, turns the highlight on, or turns it off. */
    public enum Button { NONE, SHOW, HIDE }

    private @Nullable RideBlockersPayload data;
    private @Nullable String dimension;
    private long expiresAt;
    private boolean shown;
    private long expectUntil = -1;

    RideBlockersState() {}

    // ---- pure logic -----------------------------------------------------------------------------------------

    /** The next payload shows itself when it comes before tick {@code now + EXPECT_TICKS}. */
    public void expectShow(long now) {
        expectUntil = now + EXPECT_TICKS;
    }

    /** A payload arrived while the player is in {@code dim}; the highlight lasts {@code durationTicks}. */
    public void accept(RideBlockersPayload payload, String dim, long now, long durationTicks) {
        if (payload.cells().isEmpty()) {
            RideBlockersPayload old = data;
            if (old != null && old.territory().equals(payload.territory()) && old.shape().equals(payload.shape())) clear();
            return;
        }
        data = payload;
        dimension = dim;
        expiresAt = now + durationTicks;
        shown = now <= expectUntil;
        expectUntil = -1;
    }

    /** Whether data is there and has not run out; drops it when it has. */
    private boolean live(long now) {
        if (data != null && now >= expiresAt) clear();
        return data != null;
    }

    /** The cells, or null when none are held or they have expired. */
    public @Nullable RideBlockersPayload data(long now) {
        return live(now) ? data : null;
    }

    /** Whether the highlight is drawn: data held, switched on, not expired and the player is in the dimension it belongs to. */
    public boolean active(long now, String dim) {
        if (!live(now)) return false;
        if (!dim.equals(dimension)) {
            clear();
            return false;
        }
        return shown;
    }

    /** What the screen button should offer now. */
    public Button button(long now) {
        if (!live(now)) return Button.NONE;
        return shown ? Button.HIDE : Button.SHOW;
    }

    /** Switches the highlight on or off; switching on restarts the timer. Returns whether it is on now. */
    public boolean toggle(long now, long durationTicks) {
        if (!live(now)) return false;
        shown = !shown;
        if (shown) expiresAt = now + durationTicks;
        return shown;
    }

    public void clear() {
        data = null;
        dimension = null;
        shown = false;
        expiresAt = 0;
        expectUntil = -1;
    }

    public @Nullable UUID territory() {
        RideBlockersPayload d = data;
        return d == null ? null : d.territory();
    }

    // ---- client glue ----------------------------------------------------------------------------------------

    private static long ticks() {
        return LiveConfig.get(GarrisonConfig.RIDE_BLOCKERS_HIGHLIGHT_SECONDS) * 20L;
    }

    private static long now() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0 : mc.level.getGameTime();
    }

    private static String dim() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? "" : mc.level.dimension().toString();
    }

    @Override
    public void onRideBlockers(RideBlockersPayload payload) {
        accept(payload, dim(), now(), ticks());
    }

    /** The cells to draw this frame, or null. */
    public static @Nullable RideBlockersPayload drawn() {
        long now = now();
        return INSTANCE.active(now, dim()) ? INSTANCE.data : null;
    }

    public static Button buttonNow() {
        return INSTANCE.button(now());
    }

    public static void toggleNow() {
        INSTANCE.toggle(now(), ticks());
    }

    public static void expectShowNow() {
        INSTANCE.expectShow(now());
    }

    public static void clearAll() {
        INSTANCE.clear();
    }
}
