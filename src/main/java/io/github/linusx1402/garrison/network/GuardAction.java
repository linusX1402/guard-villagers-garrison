package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardRole;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;

/** An order for one guard. Stay and set home use the guard's own position; only {@link MoveHome} names a spot. */
public sealed interface GuardAction {
    record Follow() implements GuardAction {}

    record StopFollowing() implements GuardAction {}

    record Stay() implements GuardAction {}

    record SetHome() implements GuardAction {}

    /** {@code route} is only valid with PATROL; empty means the territory's first route. */
    record Assign(UUID territory, GuardRole role, Optional<UUID> post, Optional<UUID> route) implements GuardAction {}

    /** {@code gender}: the He / She / They choice of the rename page; empty keeps the guard's gender (name tag, Personal screen). */
    record Rename(String name, Optional<io.github.linusx1402.garrison.naming.GuardGender> gender) implements GuardAction {
        public Rename(String name) {
            this(name, Optional.empty());
        }
    }

    record Release() implements GuardAction {}

    /** Recruit a village guard: the server checks reputation, a free personal slot and the emeralds again. */
    record Recruit() implements GuardAction {}

    /** Off its territory or camp duty and back to its home; owner and settlement stay. */
    record Unassign() implements GuardAction {}

    /**
     * Moves only the guard's home to {@code pos}, the block it would stand in; the duty stays. A scroll order: the sender
     * holds an orders scroll. The guard is named by its UUID (the packet's entity id is ignored), so a guard beyond the client's
     * tracking range works; it only has to be loaded. No board can send it.
     */
    record MoveHome(UUID guard, BlockPos pos) implements GuardAction {}

    /** The guard walks to a nearby saddled horse and mounts it; the server picks the horse. */
    record Mount() implements GuardAction {}

    /** The guard leaves its horse and stays on foot until told to mount again. */
    record Dismount() implements GuardAction {}

    /**
     * The guard walks to the horse with this entity UUID and mounts it. A scroll order like {@link MoveHome}: the player
     * selected the guard, then clicked the horse.
     */
    record MountHorse(UUID horse) implements GuardAction {}

    /**
     * Takes a settlement member out at the guard itself, no desk needed: it goes back to its own player as a personal
     * guard, waiting where it stands. The server checks who may do it (the guard's own player, or a manager when the
     * config allows).
     */
    record MoveOut() implements GuardAction {}

    /** The two guards on one camel change seats; sent for either of them. */
    record SwapSeats() implements GuardAction {}

    /** Both guards on one camel get off, the one behind first; sent for either of them. */
    record DismountBoth() implements GuardAction {}

    /** A settlement member drops its own home and roams all claimed chunks; the same permission as setting a home. */
    record RoamSettlement() implements GuardAction {}

    /** A guard that holds position goes back to the home it had before; the same permission as Stay. */
    record CancelStay() implements GuardAction {}

    StreamCodec<ByteBuf, GuardAction> STREAM_CODEC = ActionCodecs.byTag(
            a -> switch (a) {
                case Follow x -> 0;
                case StopFollowing x -> 1;
                case Stay x -> 2;
                case SetHome x -> 3;
                case Assign x -> 4;
                case Rename x -> 5;
                case Release x -> 6;
                case Recruit x -> 7;
                case Unassign x -> 8;
                case MoveHome x -> 9;
                case Mount x -> 10;
                case Dismount x -> 11;
                case MountHorse x -> 12;
                case MoveOut x -> 13;
                case SwapSeats x -> 14;
                case DismountBoth x -> 15;
                case RoamSettlement x -> 16;
                case CancelStay x -> 17;
            },
            StreamCodec.<ByteBuf, Follow>unit(new Follow()),
            StreamCodec.<ByteBuf, StopFollowing>unit(new StopFollowing()),
            StreamCodec.<ByteBuf, Stay>unit(new Stay()),
            StreamCodec.<ByteBuf, SetHome>unit(new SetHome()),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, Assign::territory, GuardRole.STREAM_CODEC, Assign::role,
                    ActionCodecs.OPTIONAL_UUID, Assign::post, ActionCodecs.OPTIONAL_UUID, Assign::route, Assign::new),
            StreamCodec.composite(ActionCodecs.NAME, Rename::name,
                    net.minecraft.network.codec.ByteBufCodecs.optional(io.github.linusx1402.garrison.naming.GuardGender.STREAM_CODEC), Rename::gender, Rename::new),
            StreamCodec.<ByteBuf, Release>unit(new Release()),
            StreamCodec.<ByteBuf, Recruit>unit(new Recruit()),
            StreamCodec.<ByteBuf, Unassign>unit(new Unassign()),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, MoveHome::guard, BlockPos.STREAM_CODEC, MoveHome::pos, MoveHome::new),
            StreamCodec.<ByteBuf, Mount>unit(new Mount()),
            StreamCodec.<ByteBuf, Dismount>unit(new Dismount()),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, MountHorse::horse, MountHorse::new),
            StreamCodec.<ByteBuf, MoveOut>unit(new MoveOut()),
            StreamCodec.<ByteBuf, SwapSeats>unit(new SwapSeats()),
            StreamCodec.<ByteBuf, DismountBoth>unit(new DismountBoth()),
            StreamCodec.<ByteBuf, RoamSettlement>unit(new RoamSettlement()),
            StreamCodec.<ByteBuf, CancelStay>unit(new CancelStay()));
}
