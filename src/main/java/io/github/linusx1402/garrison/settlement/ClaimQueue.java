package io.github.linusx1402.garrison.settlement;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * A bounded, de-duplicated first-in-first-out queue. Every method is synchronized, so a chunk load event that ever fires
 * off the server thread cannot corrupt it. A full queue drops its oldest entry.
 */
public final class ClaimQueue<K> {
    private final int max;
    private final LinkedHashSet<K> entries = new LinkedHashSet<>();

    public ClaimQueue(int max) {
        this.max = max;
    }

    /** Adds the key unless it is queued already; drops the oldest entry when full. */
    public synchronized void offer(K key) {
        if (entries.contains(key)) return;
        if (entries.size() >= max) {
            Iterator<K> oldest = entries.iterator();
            oldest.next();
            oldest.remove();
        }
        entries.add(key);
    }

    /** Removes and returns up to {@code limit} of the oldest entries. */
    public synchronized List<K> poll(int limit) {
        List<K> out = new ArrayList<>();
        Iterator<K> it = entries.iterator();
        while (it.hasNext() && out.size() < limit) {
            out.add(it.next());
            it.remove();
        }
        return out;
    }

    public synchronized void clear() {
        entries.clear();
    }

    public synchronized int size() {
        return entries.size();
    }
}
