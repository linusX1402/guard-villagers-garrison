package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class ClaimQueueTest {
    @Test
    void duplicatesAreQueuedOnce() {
        ClaimQueue<String> q = new ClaimQueue<>(8);
        q.offer("a");
        q.offer("b");
        q.offer("a");
        assertEquals(2, q.size());
        assertEquals(List.of("a", "b"), q.poll(5));
    }

    @Test
    void fullQueueDropsTheOldest() {
        ClaimQueue<Integer> q = new ClaimQueue<>(3);
        for (int i = 0; i < 5; i++) q.offer(i);
        assertEquals(List.of(2, 3, 4), q.poll(10));
    }

    @Test
    void pollTakesAtMostTheLimitInOrder() {
        ClaimQueue<Integer> q = new ClaimQueue<>(8);
        for (int i = 0; i < 5; i++) q.offer(i);
        assertEquals(List.of(0, 1), q.poll(2));
        assertEquals(3, q.size());
        q.clear();
        assertEquals(0, q.size());
    }

    @Test
    void survivesParallelOffers() throws Exception {
        ClaimQueue<Integer> q = new ClaimQueue<>(256);
        Thread[] threads = new Thread[4];
        for (int t = 0; t < threads.length; t++) {
            int base = t * 1000;
            threads[t] = new Thread(() -> {
                for (int i = 0; i < 1000; i++) q.offer(base + i);
            });
            threads[t].start();
        }
        for (Thread t : threads) t.join();
        assertEquals(256, q.size());
    }
}
