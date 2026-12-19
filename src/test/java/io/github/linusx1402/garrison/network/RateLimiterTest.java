package io.github.linusx1402.garrison.network;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class RateLimiterTest {
    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();

    @Test
    void burstThenRefill() {
        RateLimiter limiter = new RateLimiter(5, 0.5);
        for (int i = 0; i < 5; i++) assertTrue(limiter.tryAcquire(A, 100), "burst " + i);
        assertFalse(limiter.tryAcquire(A, 100), "empty");
        assertTrue(limiter.tryAcquire(B, 100), "another player has their own bucket");
        assertFalse(limiter.tryAcquire(A, 101), "half a token is not enough");
        assertTrue(limiter.tryAcquire(A, 102), "one token after two ticks");
        assertFalse(limiter.tryAcquire(A, 102));
    }

    @Test
    void capsAtCapacityAndForgets() {
        RateLimiter limiter = new RateLimiter(3, 1);
        assertTrue(limiter.tryAcquire(A, 0));
        for (int i = 0; i < 3; i++) assertTrue(limiter.tryAcquire(A, 10_000));
        assertFalse(limiter.tryAcquire(A, 10_000), "a long pause never stores more than the capacity");
        limiter.forget(A);
        assertEquals(0, limiter.tracked());
    }

    @Test
    void clockGoingBackwardsDoesNotMintTokens() {
        RateLimiter limiter = new RateLimiter(1, 1);
        assertTrue(limiter.tryAcquire(A, 50));
        assertFalse(limiter.tryAcquire(A, 10));
    }
}
