package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardRole;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;

/** An order for one guard. Positions are never sent: stay and set home use the guard's own position. */
public sealed interface GuardAction {
    record Follow() implements GuardAction {}

    record StopFollowing() implements GuardAction {}

    record Stay() implements GuardAction {}

    record SetHome() implements GuardAction {}

    /** {@code route} is only valid with PATROL; empty means the territory's first route. */
    record Assign(UUID territory, GuardRole role, Optional<UUID> post, Optional<UUID> route) implements GuardAction {
        public Assign(UUID territory, GuardRole role, Optional<UUID> post) {
            this(territory, role, post, Optional.empty());
        }
    }

    record Rename(String name) implements GuardAction {}

    record Release() implements GuardAction {}

    StreamCodec<ByteBuf, GuardAction> STREAM_CODEC = ActionCodecs.byTag(
            a -> switch (a) {
                case Follow x -> 0;
                case StopFollowing x -> 1;
                case Stay x -> 2;
                case SetHome x -> 3;
                case Assign x -> 4;
                case Rename x -> 5;
                case Release x -> 6;
            },
            StreamCodec.<ByteBuf, Follow>unit(new Follow()),
            StreamCodec.<ByteBuf, StopFollowing>unit(new StopFollowing()),
            StreamCodec.<ByteBuf, Stay>unit(new Stay()),
            StreamCodec.<ByteBuf, SetHome>unit(new SetHome()),
            StreamCodec.composite(UUIDUtil.STREAM_CODEC, Assign::territory, GuardRole.STREAM_CODEC, Assign::role,
                    ActionCodecs.OPTIONAL_UUID, Assign::post, ActionCodecs.OPTIONAL_UUID, Assign::route, Assign::new),
            StreamCodec.composite(ActionCodecs.NAME, Rename::name, Rename::new),
            StreamCodec.<ByteBuf, Release>unit(new Release()));
}
