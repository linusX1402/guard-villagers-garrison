package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Area;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** An edit of one territory made with the orders scroll. Shapes are validated against the limits on the server. */
public sealed interface OrdersAction {
    record AddArea(Area area) implements OrdersAction {}

    record RemoveArea(UUID area) implements OrdersAction {}

    /** A blank name gets the default "Post n". */
    record AddPost(BlockPos pos, String name) implements OrdersAction {}

    record RemovePost(UUID post) implements OrdersAction {}

    /** Starts a new route with one point; a blank name gets the default "Route n". */
    record StartRoute(String name, BlockPos pos) implements OrdersAction {}

    /** Inserts a point after index {@code after}; {@code at} is the block the client saw at that index. */
    record InsertRoutePoint(UUID route, int after, BlockPos at, BlockPos pos) implements OrdersAction {}

    record RemoveRoutePoint(UUID route, int index, BlockPos at) implements OrdersAction {}

    /** Links the last point back to the point at {@code index}. */
    record FinishRoute(UUID route, int index, BlockPos at) implements OrdersAction {}

    record RemoveRoute(UUID route) implements OrdersAction {}

    record RenamePost(UUID post, String name) implements OrdersAction {}

    record RenameRoute(UUID route, String name) implements OrdersAction {}

    /** Puts the guard with this entity UUID on a patrol route of the territory. */
    record AssignRoute(UUID guard, UUID route) implements OrdersAction {}

    /** Areas share the territory's one name namespace with posts and routes. */
    record RenameArea(UUID area, String name) implements OrdersAction {}

    /** Puts the guard with this entity UUID on a post of the territory; refused while another guard holds it. */
    record AssignPost(UUID guard, UUID post) implements OrdersAction {}

    /** Puts the guard with this entity UUID on the territory's areas (all of them, never a single one). */
    record AssignArea(UUID guard) implements OrdersAction {}

    StreamCodec<ByteBuf, OrdersAction> STREAM_CODEC = ActionCodecs.byTag(
            a -> switch (a) {
                case AddArea x -> 0;
                case RemoveArea x -> 1;
                case AddPost x -> 2;
                case RemovePost x -> 3;
                case StartRoute x -> 4;
                case InsertRoutePoint x -> 5;
                case RemoveRoutePoint x -> 6;
                case FinishRoute x -> 7;
                case RemoveRoute x -> 8;
                case RenamePost x -> 9;
                case RenameRoute x -> 10;
                case AssignRoute x -> 11;
                case RenameArea x -> 12;
                case AssignPost x -> 13;
                case AssignArea x -> 14;
            },
            StreamCodec.composite(Area.STREAM_CODEC, AddArea::area, AddArea::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemoveArea::area, RemoveArea::new),
            StreamCodec.composite(BlockPos.STREAM_CODEC, AddPost::pos, ActionCodecs.NAME, AddPost::name, AddPost::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemovePost::post, RemovePost::new),
            StreamCodec.composite(ActionCodecs.NAME, StartRoute::name, BlockPos.STREAM_CODEC, StartRoute::pos, StartRoute::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, InsertRoutePoint::route, ByteBufCodecs.VAR_INT, InsertRoutePoint::after,
                    BlockPos.STREAM_CODEC, InsertRoutePoint::at, BlockPos.STREAM_CODEC, InsertRoutePoint::pos, InsertRoutePoint::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemoveRoutePoint::route, ByteBufCodecs.VAR_INT, RemoveRoutePoint::index,
                    BlockPos.STREAM_CODEC, RemoveRoutePoint::at, RemoveRoutePoint::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, FinishRoute::route, ByteBufCodecs.VAR_INT, FinishRoute::index,
                    BlockPos.STREAM_CODEC, FinishRoute::at, FinishRoute::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemoveRoute::route, RemoveRoute::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RenamePost::post, ActionCodecs.NAME, RenamePost::name, RenamePost::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RenameRoute::route, ActionCodecs.NAME, RenameRoute::name, RenameRoute::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, AssignRoute::guard, UUIDUtil.STREAM_CODEC, AssignRoute::route, AssignRoute::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RenameArea::area, ActionCodecs.NAME, RenameArea::name, RenameArea::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, AssignPost::guard, UUIDUtil.STREAM_CODEC, AssignPost::post, AssignPost::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, AssignArea::guard, AssignArea::new));
}
