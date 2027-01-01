package io.github.linusx1402.garrison.client.screen.map;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The map colours the client has seen, per world and dimension, kept in {@link TerrainRegion}s on disk.
 *
 * <p>Threads: every method except the worker tasks is for the client thread only, and it is the only one that touches the
 * regions and the level. The single worker thread only reads and writes files; it receives copies ({@link
 * TerrainRegion#copy()}) and hands loaded regions back through a queue, so it never shares a mutable array.
 * The first IO error is logged. A file that could not be read is never written over; a failed write is tried again.
 */
public final class TerrainMemory {
    /** Regions held in memory (about 256 KiB each). More than the largest map view covers, or it would reload them all the time. */
    static final int MAX_REGIONS = 64;
    /** Changed regions are written this often (client ticks). */
    static final int SAVE_INTERVAL_TICKS = 600;
    private static final long CLOSE_WAIT_MILLIS = 3000;

    private static TerrainMemory current;

    /** The memory of the world the client is in, or null (not in a world, or it could not be set up). */
    public static TerrainMemory current() {
        return current;
    }

    public static void open(Path folder) {
        close();
        current = new TerrainMemory(folder, defaultWorker(), true);
    }

    public static void close() {
        TerrainMemory m = current;
        current = null;
        if (m != null) m.shutdown();
    }

    private record Key(String dim, int rx, int rz) {}

    private record Loaded(Key key, TerrainRegion region) {}

    private final Path folder;
    private final Executor worker;
    private final ExecutorService ownedWorker;
    private final int maxRegions;
    private final Map<Key, TerrainRegion> regions = new LinkedHashMap<>(16, 0.75f, true);
    /** Chunks recorded while their region is still loading; merged over the file when it arrives. */
    private final Map<Key, TerrainRegion> overlays = new HashMap<>();
    private final Set<Key> loading = new HashSet<>();
    private final ConcurrentLinkedQueue<Loaded> loaded = new ConcurrentLinkedQueue<>();
    /** Files that exist but could not be read this session: left alone. */
    private final Set<Key> unreadable = ConcurrentHashMap.newKeySet();
    /** Regions whose last write failed. */
    private final Set<Key> unsaved = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean logged = new AtomicBoolean();
    private int version;
    private int ticks;

    private static ExecutorService defaultWorker() {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Garrison terrain memory");
            t.setDaemon(true);
            return t;
        });
    }

    private TerrainMemory(Path folder, ExecutorService worker, boolean owned) {
        this(folder, worker, owned ? worker : null, MAX_REGIONS);
    }

    private TerrainMemory(Path folder, Executor worker, ExecutorService owned, int maxRegions) {
        this.folder = folder;
        this.worker = worker;
        this.ownedWorker = owned;
        this.maxRegions = maxRegions;
    }

    /** For tests: own executor (for instance {@code Runnable::run}) and region limit. */
    static TerrainMemory forTest(Path folder, Executor worker, int maxRegions) {
        return new TerrainMemory(folder, worker, null, maxRegions);
    }

    /** Changes whenever a region arrived from disk; the map rebuilds its queue when it sees a new value. */
    public int version() {
        return version;
    }

    /** True when the chunk is remembered. Asks for the region to be loaded when it is not in memory yet. */
    public boolean has(String dim, int cx, int cz) {
        Key key = key(dim, cx, cz);
        TerrainRegion r = regions.get(key);
        if (r == null) {
            requestLoad(key);
            return false;
        }
        return r.has(cx, cz);
    }

    /** Copies the remembered 256 packed bytes of the chunk into {@code out}; false when not (yet) known. */
    public boolean read(String dim, int cx, int cz, byte[] out) {
        TerrainRegion r = regions.get(key(dim, cx, cz));
        return r != null && r.get(cx, cz, out);
    }

    /** Remembers the chunk's packed colours (copied). */
    public void record(String dim, int cx, int cz, byte[] packed) {
        Key key = key(dim, cx, cz);
        TerrainRegion r = regions.get(key);
        if (r != null) {
            r.put(cx, cz, packed);
            return;
        }
        overlays.computeIfAbsent(key, k -> new TerrainRegion()).put(cx, cz, packed);
        requestLoad(key);
    }

    /** Once per client tick: takes loaded regions in, evicts, saves now and then. */
    public void tick() {
        drainLoaded();
        evict();
        if (++ticks >= SAVE_INTERVAL_TICKS) {
            ticks = 0;
            saveChanged();
        }
    }

    /** Writes every changed region now (asynchronously). */
    public void saveChanged() {
        for (Map.Entry<Key, TerrainRegion> e : regions.entrySet()) {
            if (e.getValue().isDirty() || unsaved.contains(e.getKey())) save(e.getKey(), e.getValue());
        }
    }

    /** Saves what changed and stops the worker, waiting only briefly. */
    public void shutdown() {
        drainLoaded();
        saveChanged();
        for (Map.Entry<Key, TerrainRegion> e : overlays.entrySet()) {
            // never loaded: merge over what the file has, on the worker, so nothing is lost
            Key key = e.getKey();
            TerrainRegion overlay = e.getValue().copy();
            worker.execute(() -> {
                TerrainRegion base = readFile(key);
                base.mergeFrom(overlay);
                write(key, base);
            });
        }
        overlays.clear();
        regions.clear();
        if (ownedWorker != null) {
            ownedWorker.shutdown();
            try {
                ownedWorker.awaitTermination(CLOSE_WAIT_MILLIS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    int regionsInMemory() {
        return regions.size();
    }

    private static Key key(String dim, int cx, int cz) {
        return new Key(dim, TerrainRegion.regionOf(cx), TerrainRegion.regionOf(cz));
    }

    private void requestLoad(Key key) {
        if (!loading.add(key)) return;
        worker.execute(() -> loaded.add(new Loaded(key, readFile(key))));
    }

    private void drainLoaded() {
        Loaded l;
        while ((l = loaded.poll()) != null) {
            loading.remove(l.key());
            TerrainRegion region = l.region();
            TerrainRegion overlay = overlays.remove(l.key());
            if (overlay != null) region.mergeFrom(overlay);
            regions.put(l.key(), region);
            version++;
        }
    }

    /** Drops the least recently used regions above the limit; a changed one is saved first. */
    private void evict() {
        if (regions.size() <= maxRegions) return;
        Iterator<Map.Entry<Key, TerrainRegion>> it = regions.entrySet().iterator();
        List<Key> unchanged = new ArrayList<>();
        while (regions.size() - unchanged.size() > maxRegions && it.hasNext()) {
            Map.Entry<Key, TerrainRegion> e = it.next();
            if (e.getValue().isDirty()) save(e.getKey(), e.getValue());
            unchanged.add(e.getKey());
        }
        for (Key k : unchanged) regions.remove(k);
    }

    private void save(Key key, TerrainRegion region) {
        TerrainRegion snapshot = region.copy();
        region.markClean();
        worker.execute(() -> write(key, snapshot));
    }

    private Path file(Key key) {
        return folder.resolve(TerrainFolders.safeName(key.dim())).resolve("r." + key.rx() + "." + key.rz() + ".bin");
    }

    // Worker thread from here: files only.

    private TerrainRegion readFile(Key key) {
        try {
            Path p = file(key);
            if (!Files.isRegularFile(p) || Files.size(p) > TerrainRegion.MAX_FILE_BYTES) return new TerrainRegion();
            return TerrainRegion.read(Files.readAllBytes(p));
        } catch (IOException | RuntimeException e) {
            unreadable.add(key);
            ioError(e);
            return new TerrainRegion();
        }
    }

    private void write(Key key, TerrainRegion snapshot) {
        if (unreadable.contains(key)) return;
        try {
            Path p = file(key);
            Files.createDirectories(p.getParent());
            Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
            Files.write(tmp, snapshot.toBytes());
            try {
                Files.move(tmp, p, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
            }
            unsaved.remove(key);
        } catch (IOException | RuntimeException e) {
            unsaved.add(key);
            ioError(e);
        }
    }

    private void ioError(Exception e) {
        if (logged.compareAndSet(false, true)) {
            LogUtils.getLogger().warn("Terrain memory: a file in {} could not be read or written", folder, e);
        }
    }
}
