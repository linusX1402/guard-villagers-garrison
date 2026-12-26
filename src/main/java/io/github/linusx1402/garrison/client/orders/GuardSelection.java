package io.github.linusx1402.garrison.client.orders;

import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Whether the scroll is in guard mode, and for which guard. The server owns the selection ({@code GuardFocusViewPayload});
 * leaving is shown at once, so the views still on their way for that guard are ignored until the server confirms. The drawing
 * mode stays untouched in {@link SelectionState}, so it is back as soon as the guard mode ends. Plain Java, unit tested.
 */
public final class GuardSelection {
    /** A deselect that the server did not confirm (dropped by its rate limit) is sent again after this many ticks. */
    public static final int RESEND_TICKS = 20;

    private @Nullable UUID guard;
    private @Nullable UUID dismissed;
    private long dismissedAt;

    public @Nullable UUID guard() {
        return guard;
    }

    /** The server's view: the selected guard, null for none. Returns true when this starts the guard mode. */
    public boolean onView(@Nullable UUID selected) {
        if (selected == null) {
            guard = null;
            dismissed = null;
            return false;
        }
        if (selected.equals(dismissed)) return false;
        boolean starts = guard == null;
        dismissed = null;
        guard = selected;
        return starts;
    }

    /** The player selects a guard: a view of one they just left counts again. */
    public void onSelect() {
        dismissed = null;
    }

    /** Ends the guard mode; true when it was on, then the server must be told. */
    public boolean leave(long now) {
        if (guard == null) return false;
        dismissed = guard;
        dismissedAt = now;
        guard = null;
        return true;
    }

    /** True when the deselect has to be sent again. */
    public boolean resend(long now) {
        if (dismissed == null || now - dismissedAt < RESEND_TICKS) return false;
        dismissedAt = now;
        return true;
    }

    public void reset() {
        guard = null;
        dismissed = null;
    }
}
