package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * An action of the Personal Guards screen (M4-S4). Guards are addressed by UUID, because the target may be far away or
 * unloaded: the server resolves the UUID against the sender's own roster only, then finds the loaded guard through the
 * roster lookup. Tags 0-10 (11 is reserved for the multi-guard order); an unknown tag fails to decode.
 */
public sealed interface PersonalAction {
    /** Asks for a fresh {@link PersonalView} (tag 0). Rate limited separately and dropped silently when too frequent. */
    record Refresh() implements PersonalAction {}

    /** The guard follows the sender; same level only (tag 1). */
    record Follow(UUID guard) implements PersonalAction {}

    /** The guard stops following, at any distance (tag 2). */
    record Unfollow(UUID guard) implements PersonalAction {}

    /** The guard waits where it stands now (tag 3). */
    record Stay(UUID guard) implements PersonalAction {}

    /** The guard guards the sender's camp: the area, or the post {@code post} (tag 4). */
    record GuardCamp(UUID guard, Optional<UUID> post) implements PersonalAction {}

    /** Moves a personal guard into the settlement of the bound board at {@code board}; the sender must be near it (tag 5). */
    record MoveIn(UUID guard, BlockPos board) implements PersonalAction {}

    /** Moves an owned settlement guard out, from anywhere; it becomes a personal guard (tag 6). */
    record MoveOut(UUID guard) implements PersonalAction {}

    /** Dismisses the guard to stray: it leaves the sender's service (tag 7). The client asks first. */
    record Dismiss(UUID guard) implements PersonalAction {}

    /** Renames the guard (tag 8). */
    record Rename(UUID guard, String name) implements PersonalAction {}

    /** Every loaded personal guard in the sender's level follows the sender (tag 9). Kept decodable; the screen sends {@link FollowAll}. */
    record RecallAll() implements PersonalAction {}

    /** All personal guards follow the sender ({@code follow}), or all that follow the sender stop (tag 10). */
    record FollowAll(boolean follow) implements PersonalAction {}

    StreamCodec<ByteBuf, PersonalAction> STREAM_CODEC = ActionCodecs.byTag(
            a -> switch (a) {
                case Refresh x -> 0;
                case Follow x -> 1;
                case Unfollow x -> 2;
                case Stay x -> 3;
                case GuardCamp x -> 4;
                case MoveIn x -> 5;
                case MoveOut x -> 6;
                case Dismiss x -> 7;
                case Rename x -> 8;
                case RecallAll x -> 9;
                case FollowAll x -> 10;
            },
            StreamCodec.unit(new Refresh()),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, Follow::guard, Follow::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, Unfollow::guard, Unfollow::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, Stay::guard, Stay::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, GuardCamp::guard, ActionCodecs.OPTIONAL_UUID, GuardCamp::post, GuardCamp::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, MoveIn::guard, BlockPos.STREAM_CODEC, MoveIn::board, MoveIn::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, MoveOut::guard, MoveOut::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, Dismiss::guard, Dismiss::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, Rename::guard, ActionCodecs.NAME, Rename::name, Rename::new),
            StreamCodec.unit(new RecallAll()),
            StreamCodec.composite(ByteBufCodecs.BOOL, FollowAll::follow, FollowAll::new));
}
