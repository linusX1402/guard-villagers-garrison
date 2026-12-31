package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.model.Limits;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;

/** Pure validation of one claim/release batch against the settlement's land. No world access. */
public final class LandRules {
    private LandRules() {}

    /** What the rules need to know about the settlement and the world around it. */
    public interface LandView {
        Set<ChunkPos> chunks();

        ChunkPos centre();

        int maxChunks();

        /** True when the chunk may be claimed by this settlement (not owned by, nor in the padding of, another). */
        boolean freeFor(ChunkPos c);

        /** Name of an area, post, patrol point or assigned guard spot inside the chunk. */
        Optional<String> blockerIn(ChunkPos c);

        /** A desk bound to this settlement stands in the chunk. */
        boolean deskIn(ChunkPos c);
    }

    public record LandBatch(Set<ChunkPos> claim, Set<ChunkPos> release) {
        public LandBatch {
            claim = Set.copyOf(claim);
            release = Set.copyOf(release);
        }
    }

    /** Lang key: {@code message.guardvillagersgarrison.land.<lower case name>}. BLOCKED carries the shape name. */
    public enum LandRefusal {
        EMPTY,
        TOO_BIG,
        TOO_FAR,
        OVERLAP,
        TAKEN,
        TOO_MANY,
        NOT_CONNECTED,
        BLOCKED,
        CENTRE,
        DESK
    }

    public record LandCheck(Optional<LandRefusal> refusal, String detail) {
        public static final LandCheck OK = new LandCheck(Optional.empty(), "");

        public boolean ok() {
            return refusal.isEmpty();
        }

        static LandCheck refuse(LandRefusal r) {
            return new LandCheck(Optional.of(r), "");
        }
    }

    private static final Comparator<ChunkPos> ORDER =
            Comparator.<ChunkPos>comparingInt(ChunkPos::x).thenComparingInt(ChunkPos::z);

    public static LandCheck check(LandView view, LandBatch batch, ChunkPos deskChunk) {
        if (batch.claim().isEmpty() && batch.release().isEmpty()) return LandCheck.refuse(LandRefusal.EMPTY);
        if (batch.claim().size() + batch.release().size() > Limits.LAND_BATCH) {
            return LandCheck.refuse(LandRefusal.TOO_BIG);
        }
        for (Set<ChunkPos> part : List.of(batch.claim(), batch.release())) {
            for (ChunkPos c : part) {
                if (Math.max(Math.abs(c.x() - deskChunk.x()), Math.abs(c.z() - deskChunk.z()))
                        > Limits.LAND_BATCH_REACH) {
                    return LandCheck.refuse(LandRefusal.TOO_FAR);
                }
            }
        }
        for (ChunkPos c : batch.claim()) {
            if (batch.release().contains(c)) return LandCheck.refuse(LandRefusal.OVERLAP);
        }

        Set<ChunkPos> current = view.chunks();
        Set<ChunkPos> claim = new HashSet<>();
        for (ChunkPos c : batch.claim()) {
            if (current.contains(c)) continue; // already ours: no-op
            if (!view.freeFor(c)) return LandCheck.refuse(LandRefusal.TAKEN);
            claim.add(c);
        }
        List<ChunkPos> release = new ArrayList<>();
        for (ChunkPos c : batch.release()) {
            if (current.contains(c)) release.add(c); // not ours: no-op
        }
        if (claim.isEmpty() && release.isEmpty()) return LandCheck.refuse(LandRefusal.EMPTY);
        release.sort(ORDER);

        for (ChunkPos c : release) {
            if (c.equals(view.centre())) return LandCheck.refuse(LandRefusal.CENTRE);
        }
        for (ChunkPos c : release) {
            if (view.deskIn(c)) return LandCheck.refuse(LandRefusal.DESK);
        }
        for (ChunkPos c : release) {
            Optional<String> blocker = view.blockerIn(c);
            if (blocker.isPresent()) return new LandCheck(Optional.of(LandRefusal.BLOCKED), blocker.get());
        }

        Set<ChunkPos> result = new HashSet<>(current);
        result.removeAll(release);
        result.addAll(claim);
        // An empty land only needs the batch itself to hang together (the centre need not be in it).
        if (!LandGeometry.connected(result)) return LandCheck.refuse(LandRefusal.NOT_CONNECTED);
        if (result.size() > view.maxChunks() && result.size() > current.size()) {
            return LandCheck.refuse(LandRefusal.TOO_MANY);
        }
        return LandCheck.OK;
    }
}
