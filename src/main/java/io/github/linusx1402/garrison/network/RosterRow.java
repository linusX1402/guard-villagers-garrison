package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A member of the settlement that is not loaded, as the saved roster knows it: listed greyed and read-only on the
 * board. There is no entity id, so no action can name it.
 *
 * @param guard the guard's entity UUID (the key of the row selection)
 * @param name its custom name, empty for the default name (cut to {@link NetLimits#TEXT})
 * @param ownerName the owner's name, empty when it has no owner or the name is unknown
 * @param lastPos where it was last seen, with the dimension
 * @param ownerIsViewer the owner is the player this snapshot is for
 * @param assignment its post, route, fixed number and home
 * @param mounted it rode its own mount when last seen
 */
public record RosterRow(UUID guard, String name, String ownerName, GuardKind kind, GuardRole role, Optional<UUID> territory,
                        GlobalPos lastPos, boolean stuck, boolean ownerIsViewer, GuardAssignment assignment, boolean mounted) {
    /** Not mounted (old callers and tests). */
    public RosterRow(UUID guard, String name, String ownerName, GuardKind kind, GuardRole role, Optional<UUID> territory,
                     GlobalPos lastPos, boolean stuck, boolean ownerIsViewer, GuardAssignment assignment) {
        this(guard, name, ownerName, kind, role, territory, lastPos, stuck, ownerIsViewer, assignment, false);
    }

    /** Without an assignment (old callers and tests). */
    public RosterRow(UUID guard, String name, String ownerName, GuardKind kind, GuardRole role, Optional<UUID> territory,
                     GlobalPos lastPos, boolean stuck, boolean ownerIsViewer) {
        this(guard, name, ownerName, kind, role, territory, lastPos, stuck, ownerIsViewer, GuardAssignment.NONE);
    }

    /** Not owned by the viewer (old callers and tests). */
    public RosterRow(UUID guard, String name, String ownerName, GuardKind kind, GuardRole role, Optional<UUID> territory,
                     GlobalPos lastPos, boolean stuck) {
        this(guard, name, ownerName, kind, role, territory, lastPos, stuck, false);
    }

    public static final StreamCodec<ByteBuf, GlobalPos> POS_CODEC = StreamCodec.composite(
            net.minecraft.resources.Identifier.STREAM_CODEC, p -> p.dimension().identifier(),
            net.minecraft.core.BlockPos.STREAM_CODEC, GlobalPos::pos,
            (dim, pos) -> GlobalPos.of(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, dim), pos));

    public static final StreamCodec<ByteBuf, RosterRow> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, RosterRow::guard,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), RosterRow::name,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), RosterRow::ownerName,
            GuardKind.STREAM_CODEC, RosterRow::kind,
            GuardRole.STREAM_CODEC, RosterRow::role,
            ActionCodecs.OPTIONAL_UUID, RosterRow::territory,
            POS_CODEC, RosterRow::lastPos,
            ByteBufCodecs.BOOL, RosterRow::stuck,
            ByteBufCodecs.BOOL, RosterRow::ownerIsViewer,
            GuardAssignment.STREAM_CODEC, RosterRow::assignment,
            ByteBufCodecs.BOOL, RosterRow::mounted,
            RosterRow::new);

    public static RosterRow of(RosterEntry e, String ownerName) {
        return of(e, ownerName, false, 0);
    }

    /** {@code ownerIsViewer}: the roster entry's owner is the viewer, so the row says "you". {@code number}: its fixed number. */
    public static RosterRow of(RosterEntry e, String ownerName, boolean ownerIsViewer, int number) {
        return of(e, ownerName, ownerIsViewer, number, "");
    }

    /** {@code place}: the shown name of the place it serves. */
    public static RosterRow of(RosterEntry e, String ownerName, boolean ownerIsViewer, int number, String place) {
        String name = e.name().length() <= NetLimits.TEXT ? e.name() : e.name().substring(0, NetLimits.TEXT);
        return new RosterRow(e.guard(), name, ownerName, e.kind(), e.role(), e.territory(), e.lastPos(), e.stuck(), ownerIsViewer,
                new GuardAssignment(e.post(), e.route(), number, e.home(), place), e.mounted());
    }
}
