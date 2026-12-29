package io.github.linusx1402.garrison.client.screen.map;

import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/**
 * Where the land map looks and what a drag is doing. The Land page rebuilds its widgets often (every snapshot refresh), so
 * this lives in the board context and a new {@link LandMapWidget} reads it back: zoom, position and a drag in progress
 * survive the rebuild. Plain data, written by the widget.
 */
public final class LandView {
    /** Pixel size of a chunk and the screen offset of chunk (baseX, baseZ) from the map's inner top-left. */
    int cell;
    int baseX;
    int baseZ;
    int offX;
    int offZ;
    /** False until the map has been fitted once; a new claim keeps the old view when this is set. */
    boolean laidOut;
    LandSelection.@Nullable Paint paint;
    @Nullable ChunkPos lastChunk;
    boolean panning;

    /** True while a mark drag or a pan is in progress. */
    public boolean dragging() {
        return paint != null || panning;
    }

    /** Ends a drag (the mouse button is up). */
    public void endDrag() {
        paint = null;
        lastChunk = null;
        panning = false;
    }

    /** Forgets position and zoom: the next map fits the claim again. */
    public void fitAgain() {
        laidOut = false;
        endDrag();
    }
}
