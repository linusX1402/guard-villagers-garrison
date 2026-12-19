package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Area;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** An edit of one territory made with the baton. Shapes are validated against the limits on the server. */
public sealed interface BatonAction {
    record AddArea(Area area) implements BatonAction {}

    record RemoveArea(UUID area) implements BatonAction {}

    record AddPost(BlockPos pos) implements BatonAction {}

    record RemovePost(UUID post) implements BatonAction {}

    record AddPatrolPoint(BlockPos pos) implements BatonAction {}

    record RemovePatrolPoint(int index) implements BatonAction {}

    record ClearPatrol() implements BatonAction {}

    StreamCodec<ByteBuf, BatonAction> STREAM_CODEC = ActionCodecs.byTag(
            a -> switch (a) {
                case AddArea x -> 0;
                case RemoveArea x -> 1;
                case AddPost x -> 2;
                case RemovePost x -> 3;
                case AddPatrolPoint x -> 4;
                case RemovePatrolPoint x -> 5;
                case ClearPatrol x -> 6;
            },
            StreamCodec.composite(Area.STREAM_CODEC, AddArea::area, AddArea::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemoveArea::area, RemoveArea::new),
            StreamCodec.composite(BlockPos.STREAM_CODEC, AddPost::pos, AddPost::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemovePost::post, RemovePost::new),
            StreamCodec.composite(BlockPos.STREAM_CODEC, AddPatrolPoint::pos, AddPatrolPoint::new),
            StreamCodec.composite(ByteBufCodecs.VAR_INT, RemovePatrolPoint::index, RemovePatrolPoint::new),
            StreamCodec.<ByteBuf, ClearPatrol>unit(new ClearPatrol()));
}
