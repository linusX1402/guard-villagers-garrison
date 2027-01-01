package io.github.linusx1402.garrison.client.screen.map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * Samples the top-down vanilla-map colours of one chunk (a 16 x 16 tile). Read-only: it asks {@code hasChunk} first and
 * never requests or loads a chunk, and it never talks to the server.
 */
public final class TerrainSampler {
    private static final int UNKNOWN = Integer.MIN_VALUE;

    private TerrainSampler() {}

    /** One column: map colour, surface height and water depth. {@code loaded == false} means no data. */
    private record Column(MapColor colour, int height, int waterDepth, boolean loaded) {}

    private static final Column UNLOADED = new Column(MapColor.NONE, 0, 0, false);

    /**
     * Fills {@code out} (256 ARGB values, row-major) with the chunk's colours. The row north of the chunk shades the
     * first row when that neighbour is loaded. False (and {@code out} untouched) when the chunk is not loaded.
     */
    public static boolean sampleChunk(ClientLevel level, int cx, int cz, int[] out) {
        if (!sampleChunkPacked(level, cx, cz, SCRATCH)) return false;
        toArgb(SCRATCH, out);
        return true;
    }

    /** Whether the client has the chunk. {@code ClientLevel.hasChunk} is no help: it answers true for every chunk. */
    static boolean isLoaded(ClientLevel level, int cx, int cz) {
        return level.getChunkSource().hasChunk(cx, cz);
    }

    /** Converts packed map colours (see {@link #sampleChunkPacked}) to ARGB; 0 stays 0 (nothing known). */
    public static void toArgb(byte[] packed, int[] out) {
        for (int i = 0; i < MapTiles.TILE * MapTiles.TILE; i++) {
            int id = packed[i] & 0xFF;
            out[i] = id == 0 ? 0 : MapColor.getColorFromPackedId(id);
        }
    }

    // Client thread only (the world is only read there); reused so sampling makes no garbage per column.
    private static final byte[] SCRATCH = new byte[MapTiles.TILE * MapTiles.TILE];
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
    private static final BlockPos.MutableBlockPos BELOW = new BlockPos.MutableBlockPos();
    private static final int[] NORTH = new int[MapTiles.TILE];

    /**
     * Like {@link #sampleChunk}, but writes vanilla's packed map colour ({@code colour id * 4 + brightness}, one byte
     * per column, 0 = nothing known). Client thread only.
     */
    public static boolean sampleChunkPacked(ClientLevel level, int cx, int cz, byte[] out) {
        if (!isLoaded(level, cx, cz)) return false;
        BlockPos.MutableBlockPos pos = POS;
        BlockPos.MutableBlockPos below = BELOW;
        int x0 = cx * MapTiles.TILE;
        int z0 = cz * MapTiles.TILE;
        int[] north = NORTH;
        for (int px = 0; px < MapTiles.TILE; px++) {
            Column n = column(level, x0 + px, z0 - 1, pos, below);
            north[px] = n.loaded() ? n.height() : UNKNOWN;
        }
        for (int pz = 0; pz < MapTiles.TILE; pz++) {
            for (int px = 0; px < MapTiles.TILE; px++) {
                int wx = x0 + px;
                int wz = z0 + pz;
                Column c = column(level, wx, wz, pos, below);
                int packed = 0;
                if (c.loaded()) {
                    int n = north[px] == UNKNOWN ? c.height() : north[px];
                    MapShading.Shade shade = c.colour() == MapColor.WATER
                            ? MapShading.water(c.waterDepth(), wx, wz)
                            : MapShading.land(c.height(), n, wx, wz);
                    packed = c.colour() == MapColor.NONE ? 0 : c.colour().getPackedId(brightness(shade));
                }
                out[pz * MapTiles.TILE + px] = (byte) packed;
                north[px] = c.loaded() ? c.height() : UNKNOWN;
            }
        }
        return true;
    }

    private static MapColor.Brightness brightness(MapShading.Shade shade) {
        return switch (shade) {
            case LOW -> MapColor.Brightness.LOW;
            case NORMAL -> MapColor.Brightness.NORMAL;
            case HIGH -> MapColor.Brightness.HIGH;
        };
    }

    private static Column column(ClientLevel level, int x, int z, BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos below) {
        if (!isLoaded(level, SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z))) {
            return UNLOADED;
        }
        int minY = level.getMinY();
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        if (y <= minY) {
            return new Column(MapColor.NONE, minY, 0, true);
        }
        BlockState state;
        do {
            pos.set(x, --y, z);
            state = level.getBlockState(pos);
        } while (state.getMapColor(level, pos) == MapColor.NONE && y > minY);

        int waterDepth = 0;
        if (y > minY && !state.getFluidState().isEmpty()) {
            int solidY = y - 1;
            BlockState belowState;
            do {
                below.set(x, solidY--, z);
                belowState = level.getBlockState(below);
                waterDepth++;
            } while (solidY > minY && !belowState.getFluidState().isEmpty());
            // like vanilla: a non-sturdy fluid block (waterlogged slab etc.) shows as the plain fluid
            if (!state.isFaceSturdy(level, pos, net.minecraft.core.Direction.UP)) {
                state = state.getFluidState().createLegacyBlock();
            }
        }
        return new Column(state.getMapColor(level, pos), y, waterDepth, true);
    }
}
