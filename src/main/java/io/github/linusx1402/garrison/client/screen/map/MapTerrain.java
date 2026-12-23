package io.github.linusx1402.garrison.client.screen.map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

/**
 * The terrain image of the territory map and when to redraw it. Owned by the board screen (one per screen, so it
 * survives widget rebuilds) and closed in {@code Screen.removed()}. A rescan starts every
 * {@link TerrainSampler#REFRESH_TICKS} ticks, or at once when the centre or the level changes. It runs
 * incrementally ({@link TerrainSampler#ROWS_PER_STEP} rows per frame) and the texture is uploaded only when the
 * whole image is done, so the shown image and its projection always match and no frame does the full scan.
 */
public final class MapTerrain implements AutoCloseable {
    private MapTexture texture;
    /** Projection of the image currently in the texture; null until the first scan has finished. */
    private MapProjection projection;
    private ClientLevel sampled;
    private long lastTick;
    private TerrainSampler.Job job;

    /** Advances the scan and returns the projection of the image the texture holds (pixel mapping for the overlays). */
    public MapProjection update(ClientLevel level, BlockPos centre) {
        MapProjection wanted = TerrainSampler.projection(centre.getX(), centre.getZ());
        long now = level.getGameTime();
        if (texture == null) {
            texture = new MapTexture(wanted.size());
            texture.upload(new int[wanted.size() * wanted.size()]); // transparent until the first scan is done
        }
        if (job != null && (job.level() != level || !job.projection().equals(wanted))) {
            job = null; // the target moved while scanning: start over for the new one
        }
        if (job == null) {
            boolean stale = projection == null || !wanted.equals(projection) || sampled != level
                    || now < lastTick || now - lastTick >= TerrainSampler.REFRESH_TICKS;
            if (stale) job = new TerrainSampler.Job(level, wanted);
        }
        if (job != null && job.step(TerrainSampler.ROWS_PER_STEP)) {
            texture.upload(job.pixels());
            projection = job.projection();
            sampled = level;
            lastTick = now;
            job = null;
        }
        return projection != null ? projection : wanted;
    }

    @Override
    public void close() {
        if (texture != null) {
            texture.close();
            texture = null;
        }
        projection = null;
        sampled = null;
        job = null;
    }
}
