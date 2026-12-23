package io.github.linusx1402.garrison.client.screen.map;

import java.util.Objects;

/**
 * The user's zoom and pan of the territory map, kept by the board screen so it survives widget rebuilds (scrolling,
 * new snapshots). It belongs to one selection and one projection: when either changes, the map falls back to the
 * automatic fit. {@code null} view means "fit automatically".
 */
public final class MapZoom {
    private Object key;
    private MapProjection.View view;

    /** The view to show for this selection: the user's own if it belongs to it, else {@code fitted}. */
    MapProjection.View resolve(Object key, MapProjection.View fitted) {
        if (view == null || !Objects.equals(key, this.key)) {
            this.key = key;
            view = null;
            return fitted;
        }
        return view;
    }

    void set(Object key, MapProjection.View view) {
        this.key = key;
        this.view = view;
    }

    /** Back to the automatic fit. */
    public void reset() {
        view = null;
    }

    public boolean zoomed() {
        return view != null;
    }
}
