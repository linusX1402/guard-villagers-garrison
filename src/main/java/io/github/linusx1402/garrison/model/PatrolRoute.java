package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** One named patrol route of a territory; {@code join} is the point the last point links back to (empty = loop). */
public record PatrolRoute(UUID id, String name, List<BlockPos> points, Optional<Integer> join) {
    public static final Codec<PatrolRoute> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(PatrolRoute::id),
            Codec.STRING.optionalFieldOf("name", "").forGetter(PatrolRoute::name),
            BlockPos.CODEC.listOf().optionalFieldOf("points", List.of()).forGetter(PatrolRoute::points),
            Codec.INT.optionalFieldOf("join").forGetter(PatrolRoute::join)).apply(i, PatrolRoute::new));

    public static final StreamCodec<ByteBuf, PatrolRoute> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PatrolRoute::id,
            ByteBufCodecs.stringUtf8(Limits.NAME_LENGTH), PatrolRoute::name,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.PATROL_POINTS)), PatrolRoute::points,
            ByteBufCodecs.optional(ByteBufCodecs.VAR_INT), PatrolRoute::join,
            PatrolRoute::new);

    public PatrolRoute {
        List<BlockPos> copy = List.copyOf(points);
        points = copy;
        join = join.filter(j -> j >= 0 && j < copy.size() && copy.size() >= 2);
    }

    public PatrolRoute(UUID id, String name, List<BlockPos> points) {
        this(id, name, points, Optional.empty());
    }

    public PatrolRoute withName(String name) {
        return new PatrolRoute(id, name, points, join);
    }

    public PatrolRoute withPoints(List<BlockPos> points, Optional<Integer> join) {
        return new PatrolRoute(id, name, points, join);
    }

    public PatrolRoute insertAfter(int after, BlockPos pos) {
        RouteMath.Result<BlockPos> r = RouteMath.insertAfter(points, join, after, pos);
        return new PatrolRoute(id, name, r.points(), r.join());
    }

    public PatrolRoute removePoint(int index) {
        RouteMath.Result<BlockPos> r = RouteMath.remove(points, join, index);
        return new PatrolRoute(id, name, r.points(), r.join());
    }

    public PatrolRoute finish(int index) {
        RouteMath.Result<BlockPos> r = RouteMath.finish(points, join, index);
        return new PatrolRoute(id, name, r.points(), r.join());
    }

    /** The indexes of one round, see {@link RouteMath#cycle}. */
    public int[] cycle() {
        return RouteMath.cycle(points.size(), join);
    }
}
