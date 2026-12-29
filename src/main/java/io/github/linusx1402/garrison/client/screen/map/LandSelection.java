package io.github.linusx1402.garrison.client.screen.map;

import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.network.LandInfo;
import io.github.linusx1402.garrison.rules.LandRules;
import io.github.linusx1402.garrison.rules.LandRules.LandBatch;
import io.github.linusx1402.garrison.rules.LandRules.LandCheck;
import io.github.linusx1402.garrison.rules.LandRules.LandRefusal;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;

/**
 * The chunks a player has marked on the land map, and what may be marked. Pure (no screen, no world): the client's mirror
 * of {@link LandRules}, so the page can disable Apply with a reason before the server refuses. The server stays the
 * authority; the final check here is {@link LandRules#check} itself on the snapshot's view of the land.
 */
public final class LandSelection {
    /** What a chunk is, seen from the settlement. */
    public enum Kind {
        /** Claimed by this settlement. */
        OWN,
        /** Free: may be claimed (when within reach of the desk). */
        FREE,
        /** Claimed by another settlement. */
        NEIGHBOUR,
        /** Next to another settlement's land: not claimable. */
        NEIGHBOUR_PADDING
    }

    /** Why an own chunk cannot be released. */
    public enum Lock {
        NONE,
        /** The chunk of the settlement centre. */
        CENTRE,
        /** A desk bound to the settlement stands here. */
        DESK,
        /** An area, post, patrol point or assigned guard spot lies here. */
        BLOCKED
    }

    public enum Mark {
        NONE,
        CLAIM,
        RELEASE
    }

    /** What a drag does to every chunk it passes, decided by the chunk it starts on. */
    public enum Paint {
        /** Start was an own chunk: mark the own chunks passed for release. */
        RELEASE,
        /** Start was a free chunk: mark the free chunks passed for claiming. */
        CLAIM,
        /** Start was already marked: remove the marks of the chunks passed. */
        CLEAR
    }

    private final Set<ChunkPos> own;
    private final ChunkPos centre;
    private final ChunkPos desk;
    private final Set<ChunkPos> blocked;
    private final Set<ChunkPos> neighbours;
    private final int maxChunks;
    private final boolean editable;
    private final Set<ChunkPos> claim = new LinkedHashSet<>();
    private final Set<ChunkPos> release = new LinkedHashSet<>();

    public LandSelection(
            Set<ChunkPos> own,
            ChunkPos centre,
            ChunkPos desk,
            Set<ChunkPos> blocked,
            Set<ChunkPos> neighbours,
            int maxChunks,
            boolean editable) {
        this.own = Set.copyOf(own);
        this.centre = centre;
        this.desk = desk;
        this.blocked = Set.copyOf(blocked);
        this.neighbours = Set.copyOf(neighbours);
        this.maxChunks = maxChunks;
        this.editable = editable;
    }

    /** Builds the selection from the board snapshot's land; {@code centre} is the settlement centre's chunk. */
    public static LandSelection of(LandInfo info, ChunkPos centre, boolean editable) {
        Set<ChunkPos> own = new HashSet<>();
        info.chunks().forEach(l -> own.add(ChunkPos.unpack(l)));
        Set<ChunkPos> blocked = new HashSet<>();
        info.blockedChunks().forEach(l -> blocked.add(ChunkPos.unpack(l)));
        Set<ChunkPos> others = new HashSet<>();
        info.neighbours().forEach(n -> n.chunks().forEach(l -> others.add(ChunkPos.unpack(l))));
        return new LandSelection(own, centre, ChunkPos.unpack(info.deskChunk()), blocked, others, info.maxChunks(), editable);
    }

    // ---- what a chunk is

    public Set<ChunkPos> own() {
        return own;
    }

    public ChunkPos centre() {
        return centre;
    }

    public ChunkPos desk() {
        return desk;
    }

    public boolean editable() {
        return editable;
    }

    public Kind kind(ChunkPos c) {
        if (own.contains(c)) return Kind.OWN;
        if (neighbours.contains(c)) return Kind.NEIGHBOUR;
        if (LandGeometry.inPaddingOrClaim(neighbours, c)) return Kind.NEIGHBOUR_PADDING;
        return Kind.FREE;
    }

    /** Why an own chunk cannot be released ({@link Lock#NONE} for chunks that are not own, too). */
    public Lock lock(ChunkPos c) {
        if (!own.contains(c)) return Lock.NONE;
        if (c.equals(centre)) return Lock.CENTRE;
        if (c.equals(desk)) return Lock.DESK;
        if (blocked.contains(c)) return Lock.BLOCKED;
        return Lock.NONE;
    }

    /** Within the distance from the desk that one batch may reach. */
    public boolean inReach(ChunkPos c) {
        return Math.max(Math.abs(c.x() - desk.x()), Math.abs(c.z() - desk.z())) <= Limits.LAND_BATCH_REACH;
    }

    /** May be marked for claiming: not owned by anyone, not next to another settlement, and within reach. */
    public boolean claimable(ChunkPos c) {
        return kind(c) == Kind.FREE && inReach(c);
    }

    /** May be marked for release: own, unlocked, and within reach. */
    public boolean releasable(ChunkPos c) {
        return kind(c) == Kind.OWN && lock(c) == Lock.NONE && inReach(c);
    }

    public Mark mark(ChunkPos c) {
        return claim.contains(c) ? Mark.CLAIM : release.contains(c) ? Mark.RELEASE : Mark.NONE;
    }

    // ---- marking

    public Set<ChunkPos> claimMarks() {
        return Set.copyOf(claim);
    }

    public Set<ChunkPos> releaseMarks() {
        return Set.copyOf(release);
    }

    public int markCount() {
        return claim.size() + release.size();
    }

    public boolean hasChanges() {
        return markCount() > 0;
    }

    /** The batch limit is reached: further chunks can be unmarked but not marked. */
    public boolean full() {
        return markCount() >= Limits.LAND_BATCH;
    }

    /**
     * Takes over the marks of {@code old} (the selection before a page rebuild or snapshot refresh) and drops the ones that
     * are no longer legal: a chunk claimed or locked by someone else meanwhile, a released chunk that got an area, marks
     * beyond the batch limit. Does nothing when this selection is read-only.
     */
    public void carryOver(LandSelection old) {
        for (ChunkPos c : old.claim) paint(Paint.CLAIM, c);
        for (ChunkPos c : old.release) paint(Paint.RELEASE, c);
    }

    public void reset() {
        claim.clear();
        release.clear();
    }

    /** Whether a drag may start on this chunk, and what it will do. Empty when the chunk cannot be marked or unmarked. */
    public Optional<Paint> begin(ChunkPos c) {
        if (!editable) return Optional.empty();
        if (mark(c) != Mark.NONE) return Optional.of(Paint.CLEAR);
        if (claimable(c) && !full()) return Optional.of(Paint.CLAIM);
        if (releasable(c) && !full()) return Optional.of(Paint.RELEASE);
        return Optional.empty();
    }

    /** Applies the paint to one chunk. True when the marks changed. Stops marking at {@link Limits#LAND_BATCH}. */
    public boolean paint(Paint paint, ChunkPos c) {
        if (!editable) return false;
        return switch (paint) {
            case CLEAR -> claim.remove(c) | release.remove(c);
            case CLAIM -> !full() && claimable(c) && claim.add(c);
            case RELEASE -> !full() && releasable(c) && release.add(c);
        };
    }

    /** Click: starts a paint on the chunk and applies it. */
    public boolean toggle(ChunkPos c) {
        return begin(c).map(p -> paint(p, c)).orElse(false);
    }

    /**
     * Applies the paint to every chunk on the straight line from {@code from} to {@code to}, both included, so a fast mouse
     * leaves no gap. The line is 8-connected (steps of one chunk in the longer direction). True when the marks changed.
     */
    public boolean paintLine(Paint paint, ChunkPos from, ChunkPos to) {
        int dx = to.x() - from.x();
        int dz = to.z() - from.z();
        int steps = Math.max(Math.abs(dx), Math.abs(dz));
        boolean changed = false;
        for (int i = 0; i <= steps; i++) {
            int x = steps == 0 ? from.x() : from.x() + Math.round((float) dx * i / steps);
            int z = steps == 0 ? from.z() : from.z() + Math.round((float) dz * i / steps);
            changed |= paint(paint, new ChunkPos(x, z));
        }
        return changed;
    }

    // ---- counts and verdict

    /** Chunks the settlement would hold after Apply. */
    public int usedAfter() {
        return own.size() + claim.size() - release.size();
    }

    public int maxChunks() {
        return maxChunks;
    }

    /** More chunks than the level allows after Apply. The server only refuses this when the claim grows. */
    public boolean overLimitAfter() {
        return usedAfter() > maxChunks;
    }

    /** The server's verdict on the marks as they stand. With nothing marked this is the EMPTY refusal. */
    public LandCheck check() {
        return LandRules.check(view(), new LandBatch(claim, release), desk);
    }

    /** Apply may be pressed: the viewer may edit and the marks pass the same rules the server applies. */
    public boolean canApply() {
        return editable && check().ok();
    }

    /** Lang key of why Apply is disabled; empty when it is enabled or nothing is marked yet. */
    public Optional<String> refusalKey() {
        if (!editable || !hasChanges()) return Optional.empty();
        return check().refusal().map(LandSelection::key);
    }

    public static String key(LandRefusal refusal) {
        return "message.guardvillagersgarrison.land." + refusal.name().toLowerCase(java.util.Locale.ROOT);
    }

    private LandRules.LandView view() {
        return new LandRules.LandView() {
            @Override
            public Set<ChunkPos> chunks() {
                return own;
            }

            @Override
            public ChunkPos centre() {
                return centre;
            }

            @Override
            public int maxChunks() {
                return maxChunks;
            }

            @Override
            public boolean freeFor(ChunkPos c) {
                return !LandGeometry.inPaddingOrClaim(neighbours, c);
            }

            @Override
            public Optional<String> blockerIn(ChunkPos c) {
                return blocked.contains(c) ? Optional.of("") : Optional.empty();
            }

            @Override
            public boolean deskIn(ChunkPos c) {
                return c.equals(desk);
            }
        };
    }
}
