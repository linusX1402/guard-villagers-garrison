package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.BlockedSpot;
import io.github.linusx1402.garrison.model.Coverage;
import io.github.linusx1402.garrison.model.GuardRole;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What is wrong in a territory right now: posts and patrol points marked blocked, the shapes (post, route or area
 * ids) that have a stuck guard, the roles it cannot serve (a {@link Coverage} bitmask) and the shapes that lie outside the
 * settlement's claimed chunks (see {@link io.github.linusx1402.garrison.land.LandShapes#outside}). Only loaded guards are seen
 * there. {@code assigned}: the guards per post and route, and under the territory's own id those of its areas; unloaded
 * guards count too.
 */
public record TerritoryStatus(List<BlockedSpot> blocked, List<StuckMark> stuck, int missing, List<UUID> outsideLand,
                              List<Assigned> assigned) {
    public static final TerritoryStatus NONE = new TerritoryStatus(List.of(), List.of(), 0, List.of());

    public static final StreamCodec<ByteBuf, TerritoryStatus> STREAM_CODEC = StreamCodec.composite(
            BlockedSpot.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.STATUS_MARKS)), TerritoryStatus::blocked,
            StuckMark.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.STATUS_MARKS)), TerritoryStatus::stuck,
            ByteBufCodecs.VAR_INT, TerritoryStatus::missing,
            net.minecraft.core.UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.STATUS_MARKS)), TerritoryStatus::outsideLand,
            Assigned.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.STATUS_MARKS)), TerritoryStatus::assigned,
            TerritoryStatus::new);

    public TerritoryStatus {
        blocked = List.copyOf(blocked.size() > NetLimits.STATUS_MARKS ? blocked.subList(0, NetLimits.STATUS_MARKS) : blocked);
        stuck = List.copyOf(stuck.size() > NetLimits.STATUS_MARKS ? stuck.subList(0, NetLimits.STATUS_MARKS) : stuck);
        missing &= 7;
        outsideLand = List.copyOf(outsideLand.size() > NetLimits.STATUS_MARKS ? outsideLand.subList(0, NetLimits.STATUS_MARKS) : outsideLand);
        assigned = List.copyOf(assigned.size() > NetLimits.STATUS_MARKS ? assigned.subList(0, NetLimits.STATUS_MARKS) : assigned);
    }

    /** No assigned guards. */
    public TerritoryStatus(List<BlockedSpot> blocked, List<StuckMark> stuck, int missing, List<UUID> outsideLand) {
        this(blocked, stuck, missing, outsideLand, List.of());
    }

    public TerritoryStatus(List<BlockedSpot> blocked, List<StuckMark> stuck, int missing) {
        this(blocked, stuck, missing, List.of());
    }

    public TerritoryStatus(List<BlockedSpot> blocked, List<StuckMark> stuck) {
        this(blocked, stuck, 0);
    }

    /** The guards at a post or on a route, or with the territory's id those of its areas; empty when there are none. */
    public java.util.Optional<Assigned> assignedAt(UUID shape) {
        return Assigned.at(assigned, shape);
    }

    /** True when the area, post or route lies outside the settlement's claimed chunks. */
    public boolean isBeyondReach(UUID shape) {
        return outsideLand.contains(shape);
    }

    /** True when the territory cannot serve the role (no area, no post, no route of 2+ points). */
    public boolean lacks(GuardRole role) {
        return (missing & Coverage.bit(role)) != 0;
    }

    /** True when the territory has nothing to guard for any role. */
    public boolean nothingToGuard() {
        return Coverage.nothing(missing);
    }

    /** The blocked mark of a post ({@code point} = {@link BlockedSpot#POST}) or route point, or null. */
    public BlockedSpot blockedAt(UUID shape, int point) {
        for (BlockedSpot b : blocked) if (b.same(shape, point)) return b;
        return null;
    }

    /** Names of the stuck guards at a post, route or area; empty when none. */
    public List<String> stuckAt(UUID shape) {
        return stuck.stream().filter(m -> m.shape().equals(shape)).map(StuckMark::guardName).toList();
    }
}
