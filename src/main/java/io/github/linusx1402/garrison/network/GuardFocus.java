package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardRole;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The guard the viewer has selected with the orders scroll. Only for guards the viewer may order; also for unloaded ones.
 *
 * @param guard      its entity UUID
 * @param entityId   its entity id, -1 while it is not loaded in the viewer's level
 * @param name       its custom name, empty for the default one (cut to {@link NetLimits#TEXT})
 * @param orders     one bit per {@code CommandPolicy.Order} the viewer may give it
 * @param territory  the territory of its duty
 * @param assignment post, route, fixed number and home
 * @param homeRadius how far a home guard roams from its home (the live config value)
 * @param lastPos    where it is, or was last seen
 */
public record GuardFocus(UUID guard, int entityId, String name, int orders, GuardRole role, Optional<UUID> territory,
                         GuardAssignment assignment, int homeRadius, GlobalPos lastPos) {
    public GuardFocus {
        if (name.length() > NetLimits.TEXT) name = name.substring(0, NetLimits.TEXT);
    }

    public boolean loaded() {
        return entityId >= 0;
    }

    public static final StreamCodec<ByteBuf, GuardFocus> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, GuardFocus::guard,
            ByteBufCodecs.VAR_INT, GuardFocus::entityId,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), GuardFocus::name,
            ByteBufCodecs.VAR_INT, GuardFocus::orders,
            GuardRole.STREAM_CODEC, GuardFocus::role,
            ActionCodecs.OPTIONAL_UUID, GuardFocus::territory,
            GuardAssignment.STREAM_CODEC, GuardFocus::assignment,
            ByteBufCodecs.VAR_INT, GuardFocus::homeRadius,
            GlobalPos.STREAM_CODEC, GuardFocus::lastPos,
            GuardFocus::new);
}
