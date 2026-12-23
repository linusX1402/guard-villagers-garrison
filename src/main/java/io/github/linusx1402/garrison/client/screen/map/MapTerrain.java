package io.github.linusx1402.garrison.client.screen.map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

/**
 * The terrain image of the territory map and when to redraw it. Owned by the board screen (one per screen, so it
 * survives widget rebuilds) and closed in {@code Screen.removed()}. Samples the client level at most every
 * {@link TerrainSampler#REFRESH_TICKS} ticks, or at once when the centre or the level changes.
 */
public final class MapTerrain implements AutoCloseable {
    private MapTexture texture;
    private MapProjection projection;
    private ClientLevel sampled;
    private long lastTick;

    /** Brings the texture up to date for this centre and returns its projection (pixel mapping for the overlays). */
    public MapProjection update(ClientLevel level, BlockPos centre) {
        MapProjection wanted = TerrainSampler.projection(centre.getX(), centre.getZ());
        long now = level.getGameTime();
        boolean stale = texture == null || !wanted.equals(projection) || sampled != level
                || now < lastTick || now - lastTick >= TerrainSampler.REFRESH_TICKS;
        if (stale) {
            if (texture == null) texture = new MapTexture(wanted.size());
            texture.upload(TerrainSampler.sample(level, wanted));
            projection = wanted;
            sampled = level;
            lastTick = now;
        }
        return projection;
    }

    @Override
    public void close() {
        if (texture != null) {
            texture.close();
            texture = null;
        }
        projection = null;
        sampled = null;
    }
}
