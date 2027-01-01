package io.github.linusx1402.garrison.client.screen.map;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * What the client remembers of one 32 x 32 chunk area: per known chunk 256 bytes (16 x 16 columns, row-major) in vanilla's
 * packed map colour format ({@code colour id * 4 + brightness}); 0 means nothing known. Pure data, no Minecraft classes.
 *
 * <p>File form: magic, version, then a deflated stream of the known-chunk bitmap (128 bytes) and the 256 bytes of every
 * known chunk in index order. {@link #read} never throws: a damaged, cut, oversized or newer file gives an empty region.
 */
public final class TerrainRegion {
    public static final int SIDE = 32;
    public static final int CHUNKS = SIDE * SIDE;
    public static final int TILE_BYTES = 256;
    static final int MAGIC = 0x47565452; // GVTR
    static final int VERSION = 1;
    /** Largest possible deflated payload is a bit over this (incompressible data); anything bigger is not ours. */
    static final int MAX_FILE_BYTES = CHUNKS * TILE_BYTES + CHUNKS / 8 + 64 * 1024;

    private final byte[] data = new byte[CHUNKS * TILE_BYTES];
    private final boolean[] known = new boolean[CHUNKS];
    private boolean dirty;

    public static int regionOf(int chunk) {
        return Math.floorDiv(chunk, SIDE);
    }

    /** Index of a chunk inside its region, 0..1023; right for negative coordinates too. */
    public static int indexOf(int cx, int cz) {
        return (cz & (SIDE - 1)) * SIDE + (cx & (SIDE - 1));
    }

    public boolean has(int cx, int cz) {
        return known[indexOf(cx, cz)];
    }

    /** Copies the chunk's 256 bytes into {@code out}; false when it is not known. */
    public boolean get(int cx, int cz, byte[] out) {
        int i = indexOf(cx, cz);
        if (!known[i]) return false;
        System.arraycopy(data, i * TILE_BYTES, out, 0, TILE_BYTES);
        return true;
    }

    private static boolean blank(byte[] bytes, int off) {
        for (int i = off; i < off + TILE_BYTES; i++) if (bytes[i] != 0) return false;
        return true;
    }

    /** Stores the chunk; marks the region changed only when the content differs. A tile without any colour is ignored. */
    public void put(int cx, int cz, byte[] tile) {
        if (blank(tile, 0)) return;
        int i = indexOf(cx, cz);
        int off = i * TILE_BYTES;
        if (known[i] && Arrays.equals(data, off, off + TILE_BYTES, tile, 0, TILE_BYTES)) return;
        System.arraycopy(tile, 0, data, off, TILE_BYTES);
        known[i] = true;
        dirty = true;
    }

    /** Adds everything {@code other} knows; its chunks win. */
    public void mergeFrom(TerrainRegion other) {
        for (int i = 0; i < CHUNKS; i++) {
            if (!other.known[i]) continue;
            System.arraycopy(other.data, i * TILE_BYTES, data, i * TILE_BYTES, TILE_BYTES);
            known[i] = true;
            dirty = true;
        }
    }

    public boolean isDirty() {
        return dirty;
    }

    public void markClean() {
        dirty = false;
    }

    public int knownCount() {
        int n = 0;
        for (boolean k : known) if (k) n++;
        return n;
    }

    /** An independent copy, so a worker can write it while the original goes on changing. */
    public TerrainRegion copy() {
        TerrainRegion r = new TerrainRegion();
        System.arraycopy(data, 0, r.data, 0, data.length);
        System.arraycopy(known, 0, r.known, 0, known.length);
        return r;
    }

    public byte[] toBytes() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(64 * 1024);
        try (DataOutputStream head = new DataOutputStream(bytes)) {
            head.writeInt(MAGIC);
            head.writeByte(VERSION);
            head.flush();
            Deflater deflater = new Deflater(Deflater.BEST_SPEED);
            try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes, deflater))) {
                byte[] bitmap = new byte[CHUNKS / 8];
                for (int i = 0; i < CHUNKS; i++) if (known[i]) bitmap[i >> 3] |= (byte) (1 << (i & 7));
                out.write(bitmap);
                for (int i = 0; i < CHUNKS; i++) if (known[i]) out.write(data, i * TILE_BYTES, TILE_BYTES);
            } finally {
                deflater.end();
            }
        } catch (IOException e) {
            throw new IllegalStateException(e); // a byte array stream does not fail
        }
        return bytes.toByteArray();
    }

    /** Reads a file; anything wrong gives an empty region. */
    public static TerrainRegion read(byte[] file) {
        TerrainRegion r = new TerrainRegion();
        if (file == null || file.length < 5 || file.length > MAX_FILE_BYTES) return r;
        try (DataInputStream head = new DataInputStream(new ByteArrayInputStream(file))) {
            if (head.readInt() != MAGIC || head.readUnsignedByte() != VERSION) return r;
            TerrainRegion parsed = new TerrainRegion();
            try (DataInputStream in = new DataInputStream(new InflaterInputStream(head))) {
                byte[] bitmap = new byte[CHUNKS / 8];
                in.readFully(bitmap);
                for (int i = 0; i < CHUNKS; i++) {
                    if ((bitmap[i >> 3] & (1 << (i & 7))) == 0) continue;
                    in.readFully(parsed.data, i * TILE_BYTES, TILE_BYTES);
                    parsed.known[i] = !blank(parsed.data, i * TILE_BYTES);
                }
                if (in.read() != -1) return r; // more than the bitmap promised
            }
            return parsed;
        } catch (IOException | RuntimeException e) {
            return new TerrainRegion();
        }
    }
}
