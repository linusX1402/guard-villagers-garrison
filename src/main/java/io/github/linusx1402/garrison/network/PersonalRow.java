package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One guard of the viewer on the Personal Guards screen, built from the saved roster plus the live guard when it is loaded.
 *
 * @param guard           the guard's entity UUID: every action names the guard by it
 * @param entityId        the entity id when loaded, else -1
 * @param name            its custom name, empty for the default name (cut to {@link NetLimits#TEXT})
 * @param place           the territory name or camp post name of its duty, empty when it has none or it is not known
 * @param lastPos         where it is (loaded) or was last seen (roster), with the dimension
 * @param loaded          a live guard was found; unloaded rows are read-only
 * @param distance        horizontal blocks from the viewer when in the viewer's dimension, else -1
 * @param follow          the follow state (S1) for loaded guards, {@link FollowState#NONE} for unloaded ones
 * @param savedFollowing  the roster says it followed someone when last seen (the label of an unloaded row)
 * @param maySimple       the viewer may give it simple orders (follow, stay, camp); false when unloaded
 * @param mayFull         the viewer may rename or dismiss it (the owner of a personal guard needs no rank); false when unloaded
 * @param settlementName  the shown name of its settlement, empty for a personal guard
 * @param mayMoveOut      a settlement guard that can be moved out now (loaded, a free personal slot)
 * @param assignment      its post, route, fixed number and home, also for unloaded guards
 * @param mounted         it rides its own mount (loaded), or did when last seen (unloaded)
 * @param partner         the other guard on its camel, when a release of this guard releases that one too; empty for a single guard,
 *                        a camel with a player in front, and unloaded rows (an unloaded guard is never released as a pair)
 * @param partnerName     the partner's custom name (empty for the default name), only set with a partner
 * @param partnerMayFull  the viewer may dismiss the partner too; if not, the server refuses to dismiss this guard
 * @param gender          the guard's saved gender
 * @param settlementId    the id of its settlement: the key that groups rows (two settlements may share a name); empty for a personal guard
 * @param ride            its mount and second rider for the preview, loaded guards on their own mount only
 * @param equipment      what it wears, for the preview; loaded guards only
 * @param vitals         health, absorption and heart style, loaded guards only
 */
public record PersonalRow(UUID guard, int entityId, String name, GuardKind kind, GuardRole role, String place, GlobalPos lastPos,
                          boolean loaded, int distance, boolean stuck, FollowState follow, boolean savedFollowing,
                          boolean maySimple, boolean mayFull, String settlementName, boolean mayMoveOut, GuardAssignment assignment,
                          boolean mounted, Optional<UUID> partner, String partnerName, boolean partnerMayFull,
                          io.github.linusx1402.garrison.naming.GuardGender gender, Optional<UUID> settlementId, Optional<RideInfo> ride,
                          Optional<GuardEquipment> equipment, Optional<GuardVitals> vitals) {
    /** No ride, look or vitals (unloaded rows, old callers and tests). */
    public PersonalRow(UUID guard, int entityId, String name, GuardKind kind, GuardRole role, String place, GlobalPos lastPos,
                       boolean loaded, int distance, boolean stuck, FollowState follow, boolean savedFollowing,
                       boolean maySimple, boolean mayFull, String settlementName, boolean mayMoveOut, GuardAssignment assignment,
                       boolean mounted, Optional<UUID> partner, String partnerName, boolean partnerMayFull,
                       io.github.linusx1402.garrison.naming.GuardGender gender, Optional<UUID> settlementId) {
        this(guard, entityId, name, kind, role, place, lastPos, loaded, distance, stuck, follow, savedFollowing, maySimple, mayFull,
                settlementName, mayMoveOut, assignment, mounted, partner, partnerName, partnerMayFull, gender, settlementId,
                Optional.empty(), Optional.empty(), Optional.empty());
    }

    /** No settlement id (old callers and tests). */
    public PersonalRow(UUID guard, int entityId, String name, GuardKind kind, GuardRole role, String place, GlobalPos lastPos,
                       boolean loaded, int distance, boolean stuck, FollowState follow, boolean savedFollowing,
                       boolean maySimple, boolean mayFull, String settlementName, boolean mayMoveOut, GuardAssignment assignment,
                       boolean mounted, Optional<UUID> partner, String partnerName, boolean partnerMayFull,
                       io.github.linusx1402.garrison.naming.GuardGender gender) {
        this(guard, entityId, name, kind, role, place, lastPos, loaded, distance, stuck, follow, savedFollowing, maySimple, mayFull,
                settlementName, mayMoveOut, assignment, mounted, partner, partnerName, partnerMayFull, gender, Optional.empty());
    }

    /** Gender not known (unloaded rows, old callers and tests): they. */
    public PersonalRow(UUID guard, int entityId, String name, GuardKind kind, GuardRole role, String place, GlobalPos lastPos,
                       boolean loaded, int distance, boolean stuck, FollowState follow, boolean savedFollowing,
                       boolean maySimple, boolean mayFull, String settlementName, boolean mayMoveOut, GuardAssignment assignment,
                       boolean mounted, Optional<UUID> partner, String partnerName, boolean partnerMayFull) {
        this(guard, entityId, name, kind, role, place, lastPos, loaded, distance, stuck, follow, savedFollowing, maySimple, mayFull,
                settlementName, mayMoveOut, assignment, mounted, partner, partnerName, partnerMayFull,
                io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL);
    }

    /** No partner (old callers and tests). */
    public PersonalRow(UUID guard, int entityId, String name, GuardKind kind, GuardRole role, String place, GlobalPos lastPos,
                       boolean loaded, int distance, boolean stuck, FollowState follow, boolean savedFollowing,
                       boolean maySimple, boolean mayFull, String settlementName, boolean mayMoveOut, GuardAssignment assignment,
                       boolean mounted) {
        this(guard, entityId, name, kind, role, place, lastPos, loaded, distance, stuck, follow, savedFollowing, maySimple, mayFull,
                settlementName, mayMoveOut, assignment, mounted, Optional.empty(), "", false);
    }

    /** Not mounted (old callers and tests). */
    public PersonalRow(UUID guard, int entityId, String name, GuardKind kind, GuardRole role, String place, GlobalPos lastPos,
                       boolean loaded, int distance, boolean stuck, FollowState follow, boolean savedFollowing,
                       boolean maySimple, boolean mayFull, String settlementName, boolean mayMoveOut, GuardAssignment assignment) {
        this(guard, entityId, name, kind, role, place, lastPos, loaded, distance, stuck, follow, savedFollowing, maySimple, mayFull,
                settlementName, mayMoveOut, assignment, false);
    }

    /** Without an assignment (old callers and tests). */
    public PersonalRow(UUID guard, int entityId, String name, GuardKind kind, GuardRole role, String place, GlobalPos lastPos,
                       boolean loaded, int distance, boolean stuck, FollowState follow, boolean savedFollowing,
                       boolean maySimple, boolean mayFull, String settlementName, boolean mayMoveOut) {
        this(guard, entityId, name, kind, role, place, lastPos, loaded, distance, stuck, follow, savedFollowing, maySimple, mayFull,
                settlementName, mayMoveOut, GuardAssignment.NONE);
    }

    public PersonalRow {
        name = cut(name);
        place = cut(place);
        settlementName = cut(settlementName);
        partnerName = cut(partnerName);
        if (partner == null) partner = Optional.empty();
        if (ride == null || !loaded) ride = Optional.empty();
        if (equipment == null || !loaded) equipment = Optional.empty();
        if (vitals == null || !loaded) vitals = Optional.empty();
        if (settlementId == null) settlementId = Optional.empty();
        if (follow == null) follow = FollowState.NONE;
        if (!loaded) entityId = -1;
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, PersonalRow> STREAM_CODEC = StreamCodec.ofMember(PersonalRow::write, PersonalRow::read);

    private static final StreamCodec<ByteBuf, String> TEXT = ByteBufCodecs.stringUtf8(NetLimits.TEXT);

    private static void write(PersonalRow r, RegistryFriendlyByteBuf buf) {
        UUIDUtil.STREAM_CODEC.encode(buf, r.guard);
        ByteBufCodecs.VAR_INT.encode(buf, r.entityId + 1);
        TEXT.encode(buf, r.name);
        GuardKind.STREAM_CODEC.encode(buf, r.kind);
        GuardRole.STREAM_CODEC.encode(buf, r.role);
        TEXT.encode(buf, r.place);
        GlobalPos.STREAM_CODEC.encode(buf, r.lastPos);
        buf.writeBoolean(r.loaded);
        ByteBufCodecs.VAR_INT.encode(buf, r.distance + 1);
        buf.writeBoolean(r.stuck);
        FollowState.STREAM_CODEC.encode(buf, r.follow);
        buf.writeBoolean(r.savedFollowing);
        buf.writeBoolean(r.maySimple);
        buf.writeBoolean(r.mayFull);
        TEXT.encode(buf, r.settlementName);
        buf.writeBoolean(r.mayMoveOut);
        GuardAssignment.STREAM_CODEC.encode(buf, r.assignment);
        buf.writeBoolean(r.mounted);
        ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).encode(buf, r.partner);
        TEXT.encode(buf, r.partnerName);
        buf.writeBoolean(r.partnerMayFull);
        io.github.linusx1402.garrison.naming.GuardGender.STREAM_CODEC.encode(buf, r.gender);
        ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).encode(buf, r.settlementId);
        ByteBufCodecs.optional(RideInfo.STREAM_CODEC).encode(buf, r.ride);
        ByteBufCodecs.optional(GuardEquipment.STREAM_CODEC).encode(buf, r.equipment);
        ByteBufCodecs.optional(GuardVitals.STREAM_CODEC).encode(buf, r.vitals);
    }

    private static PersonalRow read(RegistryFriendlyByteBuf buf) {
        UUID guard = UUIDUtil.STREAM_CODEC.decode(buf);
        int entityId = ByteBufCodecs.VAR_INT.decode(buf) - 1;
        String name = TEXT.decode(buf);
        GuardKind kind = GuardKind.STREAM_CODEC.decode(buf);
        GuardRole role = GuardRole.STREAM_CODEC.decode(buf);
        String place = TEXT.decode(buf);
        GlobalPos pos = GlobalPos.STREAM_CODEC.decode(buf);
        boolean loaded = buf.readBoolean();
        int distance = ByteBufCodecs.VAR_INT.decode(buf) - 1;
        boolean stuck = buf.readBoolean();
        FollowState follow = FollowState.STREAM_CODEC.decode(buf);
        boolean savedFollowing = buf.readBoolean();
        boolean maySimple = buf.readBoolean();
        boolean mayFull = buf.readBoolean();
        String settlement = TEXT.decode(buf);
        boolean mayMoveOut = buf.readBoolean();
        return new PersonalRow(guard, entityId, name, kind, role, place, pos, loaded, distance, stuck, follow, savedFollowing,
                maySimple, mayFull, settlement, mayMoveOut, GuardAssignment.STREAM_CODEC.decode(buf), buf.readBoolean(),
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).decode(buf), TEXT.decode(buf), buf.readBoolean(),
                io.github.linusx1402.garrison.naming.GuardGender.STREAM_CODEC.decode(buf),
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC).decode(buf), ByteBufCodecs.optional(RideInfo.STREAM_CODEC).decode(buf),
                ByteBufCodecs.optional(GuardEquipment.STREAM_CODEC).decode(buf), ByteBufCodecs.optional(GuardVitals.STREAM_CODEC).decode(buf));
    }

    private static String cut(String text) {
        if (text == null) return "";
        return text.length() <= NetLimits.TEXT ? text : text.substring(0, NetLimits.TEXT);
    }
}
