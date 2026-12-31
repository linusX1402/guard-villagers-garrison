package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Area;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A change to the sender's own camp (spec Phase 4). The camp is never named: the server looks it up by the sender. Shapes
 * and spots are validated against the camp limits on the server. Tags 8 to 13 (P3) are the camp's single patrol route; it is
 * never named in them, a camp has at most one. Tag 7 is the scroll order AssignGuard.
 */
public sealed interface CampAction {
    /** Sets up a camp at the sender's feet (tag 0). */
    record SetUp() implements CampAction {}

    /** Breaks the sender's camp (tag 1). */
    record Break() implements CampAction {}

    /** Replaces the camp's area (tag 2). */
    record SetArea(Area area) implements CampAction {}

    /** Adds a post; a blank name gets the default "Camp post n" (tag 3). */
    record AddPost(BlockPos pos, String name) implements CampAction {}

    /** Removes a post (tag 4). */
    record RemovePost(UUID post) implements CampAction {}

    /**
     * M4-S3: selects the sender's camp on their orders scroll ({@code on}), which deselects any territory, or deselects it
     * (tag 5). Needs an orders scroll in the inventory.
     */
    record Select(boolean on) implements CampAction {}

    /** M4-S3: renames a post of the camp (tag 6). */
    record RenamePost(UUID post, String name) implements CampAction {}

    /** P3: starts the camp's route with one point (tag 8). */
    record StartRoute(BlockPos pos) implements CampAction {}

    /** P3: inserts a point after the point {@code after}, which must still be {@code at} (tag 9). */
    record InsertRoutePoint(int after, BlockPos at, BlockPos pos) implements CampAction {}

    /** P3: removes the point at {@code index}, which must still be {@code at}; the last point takes the route (tag 10). */
    record RemoveRoutePoint(int index, BlockPos at) implements CampAction {}

    /** P3: links the last point back to the point at {@code index} (tag 11). */
    record FinishRoute(int index, BlockPos at) implements CampAction {}

    /** P3: removes the route (tag 12). */
    record RemoveRoute() implements CampAction {}

    /** P3: puts one of the sender's personal guards on the camp route (tag 13). */
    record AssignRoute(UUID guard) implements CampAction {}

    /**
     * Puts the guard with this entity UUID on the sender's camp: the area, or the post {@code post} (tag 7). A scroll order:
     * the sender holds an orders scroll (any guard distance, the guard only has to be loaded).
     */
    record AssignGuard(UUID guard, Optional<UUID> post) implements CampAction {}

    StreamCodec<ByteBuf, CampAction> STREAM_CODEC = ActionCodecs.byTag(
            a -> switch (a) {
                case SetUp x -> 0;
                case Break x -> 1;
                case SetArea x -> 2;
                case AddPost x -> 3;
                case RemovePost x -> 4;
                case Select x -> 5;
                case RenamePost x -> 6;
                case AssignGuard x -> 7;
                case StartRoute x -> 8;
                case InsertRoutePoint x -> 9;
                case RemoveRoutePoint x -> 10;
                case FinishRoute x -> 11;
                case RemoveRoute x -> 12;
                case AssignRoute x -> 13;
            },
            StreamCodec.unit(new SetUp()),
            StreamCodec.unit(new Break()),
            StreamCodec.composite(Area.STREAM_CODEC, SetArea::area, SetArea::new),
            StreamCodec.composite(BlockPos.STREAM_CODEC, AddPost::pos, ActionCodecs.NAME, AddPost::name, AddPost::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemovePost::post, RemovePost::new),
            StreamCodec.composite(ByteBufCodecs.BOOL, Select::on, Select::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RenamePost::post, ActionCodecs.NAME, RenamePost::name, RenamePost::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, AssignGuard::guard, ActionCodecs.OPTIONAL_UUID, AssignGuard::post, AssignGuard::new),
            StreamCodec.composite(BlockPos.STREAM_CODEC, StartRoute::pos, StartRoute::new),
            StreamCodec.composite(ByteBufCodecs.VAR_INT, InsertRoutePoint::after, BlockPos.STREAM_CODEC, InsertRoutePoint::at,
                    BlockPos.STREAM_CODEC, InsertRoutePoint::pos, InsertRoutePoint::new),
            StreamCodec.composite(ByteBufCodecs.VAR_INT, RemoveRoutePoint::index, BlockPos.STREAM_CODEC, RemoveRoutePoint::at,
                    RemoveRoutePoint::new),
            StreamCodec.composite(ByteBufCodecs.VAR_INT, FinishRoute::index, BlockPos.STREAM_CODEC, FinishRoute::at, FinishRoute::new),
            StreamCodec.unit(new RemoveRoute()),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, AssignRoute::guard, AssignRoute::new));
}
