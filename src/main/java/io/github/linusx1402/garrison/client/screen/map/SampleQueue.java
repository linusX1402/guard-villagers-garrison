package io.github.linusx1402.garrison.client.screen.map;

import java.util.Iterator;
import java.util.LinkedHashSet;

/** Chunks waiting to be sampled: first in, first out, a chunk queued twice waits once. Pure. */
public final class SampleQueue {
    private final LinkedHashSet<Long> queue = new LinkedHashSet<>();

    public void add(long key) {
        queue.add(key);
    }

    public void remove(long key) {
        queue.remove(key);
    }

    public boolean contains(long key) {
        return queue.contains(key);
    }

    public int size() {
        return queue.size();
    }

    public void clear() {
        queue.clear();
    }

    /** Takes up to {@code max} keys off the front into {@code out}; returns how many. */
    public int poll(long[] out, int max) {
        int n = 0;
        Iterator<Long> it = queue.iterator();
        while (n < max && n < out.length && it.hasNext()) {
            out[n++] = it.next();
            it.remove();
        }
        return n;
    }
}
