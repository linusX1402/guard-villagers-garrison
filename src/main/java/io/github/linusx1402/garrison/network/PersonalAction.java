package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * An action of the Personal Guards screen (M4-S4). Guards are addressed by UUID, because the target may be far away or
 * unloaded: the server resolves the UUID against the sender's own roster only, then finds the loaded guard through the
 * roster lookup. Tags 0-15; an unknown tag fails to decode.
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

    /** All personal guards follow the sender ({@code follow}), or all that follow the sender stop (tag 11). */
    record FollowAll(boolean follow) implements PersonalAction {}

    /** The orders the multi-select of the Personal Guards screen gives to several guards at once. Append-only: the codec uses the ordinal. */
    enum MultiOrder {
        FOLLOW, UNFOLLOW, STAY, SET_HOME, MOVE_IN, MOVE_OUT, GUARD_CAMP, DISMISS, CANCEL_STAY;

        public static final StreamCodec<ByteBuf, MultiOrder> STREAM_CODEC = ByteBufCodecs.enumCodec(MultiOrder.class, MultiOrder::ordinal);
    }

    /** One order for several guards; the server checks each guard on its own. {@code board} is only used by MOVE_IN (tag 12). */
    record Multi(List<UUID> guards, MultiOrder order, Optional<BlockPos> board) implements PersonalAction {
        public Multi {
            guards = List.copyOf(guards);
        }
    }

    /** Adds a player to the sender's personal trust list, by name (tag 13). The server resolves the name and checks rank and limit. */
    record AddTrusted(String name) implements PersonalAction {}

    /** Removes a player from the sender's personal trust list (tag 14). */
    record RemoveTrusted(UUID player) implements PersonalAction {}

    /** A guard that holds position goes back to the home it had before (tag 15). */
    record CancelStay(UUID guard) implements PersonalAction {}

    /** Takes the guard off the camp; it goes home and stays the sender's (tag 10). */
    record Unassign(UUID guard) implements PersonalAction {}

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
                case Unassign x -> 10;
                case FollowAll x -> 11;
                case Multi x -> 12;
                case AddTrusted x -> 13;
                case RemoveTrusted x -> 14;
                case CancelStay x -> 15;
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
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, Unassign::guard, Unassign::new),
            StreamCodec.composite(ByteBufCodecs.BOOL, FollowAll::follow, FollowAll::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.MULTI_GUARDS)), Multi::guards,
                    MultiOrder.STREAM_CODEC, Multi::order, ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Multi::board, Multi::new),
            StreamCodec.composite(ActionCodecs.NAME, AddTrusted::name, AddTrusted::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, RemoveTrusted::player, RemoveTrusted::new),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, CancelStay::guard, CancelStay::new));
}
