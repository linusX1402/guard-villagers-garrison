package io.github.linusx1402.garrison.client.screen.map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * Samples a top-down vanilla-map-coloured image of the chunks the client already has. Read-only: it asks
 * {@code hasChunk} first and never requests or loads a chunk, and it never talks to the server.
 *
 * <p>Area: the map covers a fixed {@link #HALF_SIZE} blocks around the settlement centre (the server's
 * settlement radius is config and not known to the client; 96 blocks matches the default village footprint).
 * Columns in unloaded chunks stay fully transparent so the map paper shows through.
 */
public final class TerrainSampler {
    /** Half the side of the mapped square, in blocks. */
    public static final int HALF_SIZE = 96;
    public static final int BLOCKS_PER_PIXEL = 1;
    /** The screen re-samples at most this often (ticks), or when its snapshot changes; never per frame. */
    public static final int REFRESH_TICKS = 40;

    private TerrainSampler() {}

    public static MapProjection projection(int centreX, int centreZ) {
        return new MapProjection(centreX, centreZ, HALF_SIZE, BLOCKS_PER_PIXEL);
    }

    /** One column: map colour, surface height and water depth. {@code loaded == false} means no data. */
    private record Column(MapColor colour, int height, int waterDepth, boolean loaded) {}

    private static final Column UNLOADED = new Column(MapColor.NONE, 0, 0, false);

    /** @return {@code size * size} ARGB pixels, row-major from the north-west corner. */
    public static int[] sample(ClientLevel level, MapProjection p) {
        int size = p.size();
        int[] argb = new int[size * size];
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
        int[] northHeights = new int[size];
        boolean[] northKnown = new boolean[size];
        for (int pz = 0; pz < size; pz++) {
            for (int px = 0; px < size; px++) {
                int wx = p.worldX(px);
                int wz = p.worldZ(pz);
                Column c = column(level, wx, wz, pos, below);
                if (c.loaded()) {
                    int north = northKnown[px] ? northHeights[px] : c.height();
                    if (pz == 0) {
                        Column n = column(level, wx, wz - 1, pos, below);
                        north = n.loaded() ? n.height() : c.height();
                    }
                    MapShading.Shade shade = c.colour() == MapColor.WATER
                        ? MapShading.water(c.waterDepth(), px, pz)
                        : MapShading.land(c.height(), north, px, pz);
                    argb[pz * size + px] = c.colour().calculateARGBColor(brightness(shade));
                }
                northHeights[px] = c.height();
                northKnown[px] = c.loaded();
            }
        }
        return argb;
    }

    private static MapColor.Brightness brightness(MapShading.Shade shade) {
        return switch (shade) {
            case LOW -> MapColor.Brightness.LOW;
            case NORMAL -> MapColor.Brightness.NORMAL;
            case HIGH -> MapColor.Brightness.HIGH;
        };
    }

    private static Column column(ClientLevel level, int x, int z, BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos below) {
        if (!level.hasChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z))) {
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
