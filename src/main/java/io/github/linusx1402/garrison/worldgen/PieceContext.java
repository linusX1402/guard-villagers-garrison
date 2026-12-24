package io.github.linusx1402.garrison.worldgen;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The piece list of the structure that is being placed on this thread.
 *
 * <p>Why: {@code SinglePoolElement.place} has no view of its sibling pieces, but {@code StructureStart.placeInChunk}
 * does, and it runs one structure's pieces on one worldgen thread. The mixin on it enters the list here before the
 * pieces are placed and exits in a {@code finally}, so code called from a piece can read {@link #current()}. Entering
 * nests (the previous list is restored on exit).
 */
public final class PieceContext {
    private static final ThreadLocal<Deque<List<HorsePens.PieceRef>>> STACK = ThreadLocal.withInitial(ArrayDeque::new);

    /** Test aid: how often the {@code StructureStart} mixin entered a context. Lets a test prove the mixin applied. */
    public static final AtomicInteger ENTERED = new AtomicInteger();

    private PieceContext() {}

    /** The piece list of the structure being placed on this thread, or null outside {@code placeInChunk}. */
    public static List<HorsePens.PieceRef> current() {
        return STACK.get().peek();
    }

    public static void enter(List<HorsePens.PieceRef> pieces) {
        STACK.get().push(pieces);
        ENTERED.incrementAndGet();
    }

    /** Leaves the innermost context; the previous one (or null) is current again. */
    public static void exit() {
        Deque<List<HorsePens.PieceRef>> stack = STACK.get();
        stack.poll();
        if (stack.isEmpty()) STACK.remove();
    }
}
