package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.Area;
import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A change to the sender's own camp (spec Phase 4). The camp is never named: the server looks it up by the sender. Shapes
 * and spots are validated against the camp limits on the server. Tag 7 is still free.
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
     * (tag 5). The only camp action that needs an orders scroll in the inventory.
     */
    record Select(boolean on) implements CampAction {}

    /** M4-S3: renames a post of the camp (tag 6). */
    record RenamePost(UUID post, String name) implements CampAction {}

    StreamCodec<ByteBuf, CampAction> STREAM_CODEC = ActionCodecs.byTag(
            a -> switch (a) {
                case SetUp x -> 0;
                case Break x -> 1;
                case SetArea x -> 2;
                case AddPost x -> 3;
                case RemovePost x -> 4;
                case Select x -> 5;
                case RenamePost x -> 6;
            },
            StreamCodec.unit(new SetUp()),
            StreamCodec.unit(new Break()),
            StreamCodec.composite(Area.STREAM_CODEC, SetArea::area, SetArea::new),
            StreamCodec.composite(BlockPos.STREAM_CODEC, AddPost::pos, ActionCodecs.NAME, AddPost::name, AddPost::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemovePost::post, RemovePost::new),
            StreamCodec.composite(ByteBufCodecs.BOOL, Select::on, Select::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RenamePost::post, ActionCodecs.NAME, RenamePost::name, RenamePost::new));
}
