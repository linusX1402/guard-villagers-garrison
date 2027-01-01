package io.github.linusx1402.garrison.client.screen.map;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Random;
import java.util.zip.Deflater;
import org.junit.jupiter.api.Test;

class TerrainRegionTest {
    private static byte[] tile(long seed) {
        byte[] t = new byte[TerrainRegion.TILE_BYTES];
        new Random(seed).nextBytes(t);
        t[0] = 1;
        return t;
    }

    @Test
    void roundTrip() {
        TerrainRegion r = new TerrainRegion();
        r.put(0, 0, tile(1));
        r.put(-31, -30, tile(2));
        r.put(31, 31, tile(3));
        TerrainRegion back = TerrainRegion.read(r.toBytes());
        assertEquals(3, back.knownCount());
        byte[] out = new byte[256];
        assertTrue(back.get(-31, -30, out));
        assertArrayEquals(tile(2), out);
        assertTrue(back.get(31, 31, out));
        assertArrayEquals(tile(3), out);
        assertFalse(back.has(1, 0));
    }

    @Test
    void arithmeticWithNegativeCoordinates() {
        assertEquals(-1, TerrainRegion.regionOf(-1));
        assertEquals(-1, TerrainRegion.regionOf(-32));
        assertEquals(-2, TerrainRegion.regionOf(-33));
        assertEquals(1, TerrainRegion.regionOf(32));
        assertEquals(1023, TerrainRegion.indexOf(-1, -1));
        assertEquals(0, TerrainRegion.indexOf(-32, -32));
        assertEquals(TerrainRegion.indexOf(5, 7), TerrainRegion.indexOf(5 - 64, 7 + 32));
    }

    @Test
    void sameContentIsNotAChange() {
        TerrainRegion r = new TerrainRegion();
        r.put(3, 4, tile(1));
        r.markClean();
        r.put(3, 4, tile(1));
        assertFalse(r.isDirty());
        r.put(3, 4, tile(2));
        assertTrue(r.isDirty());
    }

    @Test
    void damagedCutAndWrongFilesReadAsEmpty() {
        TerrainRegion r = new TerrainRegion();
        for (int i = 0; i < 40; i++) r.put(i % 32, i / 32, tile(i));
        byte[] good = r.toBytes();
        assertEquals(40, TerrainRegion.read(good).knownCount());
        assertEquals(0, TerrainRegion.read(Arrays.copyOf(good, good.length / 2)).knownCount());
        assertEquals(0, TerrainRegion.read(Arrays.copyOf(good, 3)).knownCount());
        assertEquals(0, TerrainRegion.read(new byte[0]).knownCount());
        assertEquals(0, TerrainRegion.read(null).knownCount());
        byte[] noise = new byte[good.length];
        new Random(9).nextBytes(noise);
        assertEquals(0, TerrainRegion.read(noise).knownCount());
        byte[] flipped = good.clone();
        for (int i = 20; i < flipped.length; i += 7) flipped[i] ^= 0x5A;
        assertDoesNotThrow(() -> TerrainRegion.read(flipped));
        byte[] newer = good.clone();
        newer[4] = TerrainRegion.VERSION + 1;
        assertEquals(0, TerrainRegion.read(newer).knownCount());
    }

    @Test
    void oversizedFilesAreRejected() {
        assertEquals(0, TerrainRegion.read(new byte[TerrainRegion.MAX_FILE_BYTES + 1]).knownCount());
        // a small file that inflates to far more than a region can hold
        TerrainRegion r = new TerrainRegion();
        r.put(0, 0, tile(1));
        byte[] good = r.toBytes();
        byte[] big = new byte[8 * 1024 * 1024];
        Deflater d = new Deflater();
        d.setInput(big);
        d.finish();
        byte[] z = new byte[64 * 1024];
        int n = d.deflate(z);
        byte[] bomb = new byte[5 + n];
        System.arraycopy(good, 0, bomb, 0, 5);
        System.arraycopy(z, 0, bomb, 5, n);
        assertEquals(0, TerrainRegion.read(bomb).knownCount());
    }

    @Test
    void aBlankTileNeverReplacesKnownTerrain() {
        TerrainRegion r = new TerrainRegion();
        byte[] tile = new byte[TerrainRegion.TILE_BYTES];
        r.put(1, 1, tile);
        org.junit.jupiter.api.Assertions.assertFalse(r.has(1, 1));
        tile[7] = 5;
        r.put(1, 1, tile);
        r.put(1, 1, new byte[TerrainRegion.TILE_BYTES]);
        byte[] out = new byte[TerrainRegion.TILE_BYTES];
        org.junit.jupiter.api.Assertions.assertTrue(r.get(1, 1, out));
        org.junit.jupiter.api.Assertions.assertEquals(5, out[7]);
    }
}
