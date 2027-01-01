package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.rules.MoveRules;
import io.github.linusx1402.garrison.rules.RecruitRules;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The state flags of a listed guard, grouped so later states (follow state) extend this record instead of the flat
 * {@link GuardEntry}. {@code stuck}: the guard failed {@code stuckAfterFailures} times to reach its duty and holds
 * where it gave up. {@code kind}: village, settlement-owned, personal or stray, derived on the server. {@code orders}:
 * one bit per {@code CommandPolicy.Order} the viewer may give this guard; it only decides which cards are drawn, the
 * server checks every order again. {@code recruit}: whether this viewer sees a Recruit card, and why it is greyed out.
 * {@code move}: the Move in / Move out card at a board (board snapshots only, the viewer's own guards only).
 * {@code follow}: whether it follows this viewer, for the Follow / Unfollow toggle. {@code guard}: its entity UUID, which
 * the scroll selects it by. {@code assignment}: its post, route, fixed number and home. {@code mounted}: it rides its own
 * mount (picks Mount or Dismount on the card, and shows the saddle icon by the name). {@code mountOrdered}: a Mount order stands and it is not on the mount yet (the card says Cancel mounting).
 * {@code ride}: its mount and second rider, for the preview. {@code canSwap}: it shares a camel with another guard and the viewer may command both, so the Swap places card is drawn.
 */
public record GuardStatus(boolean stuck, GuardKind kind, int orders, RecruitOffer recruit, MoveOffer move,
                          Ownership ownership, Follow follow, UUID guard, GuardAssignment assignment, boolean mounted, boolean canSwap,
                          boolean mountOrdered, Optional<RideInfo> ride) {
    /** Stands for "not known" (old callers and tests). */
    public static final UUID NO_GUARD = new UUID(0L, 0L);

    /** Not stuck, a stray, no orders. */
    public static final GuardStatus NONE = new GuardStatus(false, GuardKind.STRAY, 0);

    /** The kind defaults to {@link GuardKind#STRAY}, the kind of a guard with no owner and no settlement. */
    public GuardStatus(boolean stuck) {
        this(stuck, GuardKind.STRAY);
    }

    /** No orders allowed. */
    public GuardStatus(boolean stuck, GuardKind kind) {
        this(stuck, kind, 0);
    }

    /** No Recruit card. */
    public GuardStatus(boolean stuck, GuardKind kind, int orders) {
        this(stuck, kind, orders, RecruitOffer.NONE);
    }

    /** No move card. */
    public GuardStatus(boolean stuck, GuardKind kind, int orders, RecruitOffer recruit) {
        this(stuck, kind, orders, recruit, MoveOffer.NONE);
    }

    /** No ownership facts. */
    public GuardStatus(boolean stuck, GuardKind kind, int orders, RecruitOffer recruit, MoveOffer move) {
        this(stuck, kind, orders, recruit, move, Ownership.NONE);
    }

    /** No follow state. */
    public GuardStatus(boolean stuck, GuardKind kind, int orders, RecruitOffer recruit, MoveOffer move, Ownership ownership) {
        this(stuck, kind, orders, recruit, move, ownership, Follow.NONE);
    }

    /** No UUID and no assignment. */
    public GuardStatus(boolean stuck, GuardKind kind, int orders, RecruitOffer recruit, MoveOffer move, Ownership ownership, Follow follow) {
        this(stuck, kind, orders, recruit, move, ownership, follow, NO_GUARD, GuardAssignment.NONE);
    }

    /** Not mounted. */
    public GuardStatus(boolean stuck, GuardKind kind, int orders, RecruitOffer recruit, MoveOffer move, Ownership ownership, Follow follow,
                       UUID guard, GuardAssignment assignment) {
        this(stuck, kind, orders, recruit, move, ownership, follow, guard, assignment, false);
    }

    /** No Swap places card. */
    public GuardStatus(boolean stuck, GuardKind kind, int orders, RecruitOffer recruit, MoveOffer move, Ownership ownership, Follow follow,
                       UUID guard, GuardAssignment assignment, boolean mounted) {
        this(stuck, kind, orders, recruit, move, ownership, follow, guard, assignment, mounted, false);
    }

    /** No mount order standing. */
    public GuardStatus(boolean stuck, GuardKind kind, int orders, RecruitOffer recruit, MoveOffer move, Ownership ownership, Follow follow,
                       UUID guard, GuardAssignment assignment, boolean mounted, boolean canSwap) {
        this(stuck, kind, orders, recruit, move, ownership, follow, guard, assignment, mounted, canSwap, false);
    }

    /** No camel partner. */
    public GuardStatus(boolean stuck, GuardKind kind, int orders, RecruitOffer recruit, MoveOffer move, Ownership ownership, Follow follow,
                       UUID guard, GuardAssignment assignment, boolean mounted, boolean canSwap, boolean mountOrdered) {
        this(stuck, kind, orders, recruit, move, ownership, follow, guard, assignment, mounted, canSwap, mountOrdered, Optional.empty());
    }

    public GuardStatus {
        if (ride == null) ride = Optional.empty();
        if (recruit == null) recruit = RecruitOffer.NONE;
        if (move == null) move = MoveOffer.NONE;
        if (ownership == null) ownership = Ownership.NONE;
        if (follow == null) follow = Follow.NONE;
        if (guard == null) guard = NO_GUARD;
        if (assignment == null) assignment = GuardAssignment.NONE;
    }

    /**
     * Ownership facts of one guard for one viewer, all from the stored owner (never the leader of a following guard).
     * {@code ownerName} is empty when the guard has no owner or the name is unknown; {@code ownerIsViewer} is true for
     * the viewer's own guards. {@code settlementName} is the shown name of the settlement it is a member of, empty for
     * a non-member. {@code settlementId} is that settlement's id (empty for a non-member), so a screen can match by id and not by name. {@code originName} is the name of the settlement it was recruited from, empty when there is none or
     * it no longer exists. Names are cut to {@link NetLimits#TEXT}.
     */
    public record Ownership(String ownerName, boolean ownerIsViewer, String settlementName, String originName,
                           Optional<UUID> settlementId) {
        public static final Ownership NONE = new Ownership("", false, "", "");

        public Ownership(String ownerName, boolean ownerIsViewer, String settlementName, String originName) {
            this(ownerName, ownerIsViewer, settlementName, originName, Optional.empty());
        }

        public Ownership {
            if (ownerName == null) ownerName = "";
            if (settlementName == null) settlementName = "";
            if (originName == null) originName = "";
            if (settlementId == null) settlementId = Optional.empty();
        }

        public static final StreamCodec<ByteBuf, Ownership> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(NetLimits.TEXT), Ownership::ownerName,
                ByteBufCodecs.BOOL, Ownership::ownerIsViewer,
                ByteBufCodecs.stringUtf8(NetLimits.TEXT), Ownership::settlementName,
                ByteBufCodecs.stringUtf8(NetLimits.TEXT), Ownership::originName,
                ActionCodecs.OPTIONAL_UUID, Ownership::settlementId,
                Ownership::new);
    }

    /**
     * The Recruit card for one viewer, computed on the server per viewer. {@code reason} {@link RecruitRules.Reason#NONE}:
     * no card; {@code OK}: an active card; any other reason: a greyed-out card that says why. The numbers fill the texts:
     * {@code cost} and {@code emeralds} (in the viewer's inventory), {@code reputation} (the viewer's, rounded down) and
     * {@code needed} (rounded up), {@code slots} (the personal guard cap), {@code used} (the viewer's personal guards now), {@code pair} (a camel pair: the price and the two slots are for both guards). Only drawing depends on it; the server checks again.
     */
    public record RecruitOffer(RecruitRules.Reason reason, int cost, int emeralds, int reputation, int needed, int slots, boolean pair,
                               int used) {
        public static final RecruitOffer NONE = new RecruitOffer(RecruitRules.Reason.NONE, 0, 0, 0, 0, 0);

        /** A single guard: the card has no pair text. */
        public RecruitOffer(RecruitRules.Reason reason, int cost, int emeralds, int reputation, int needed, int slots) {
            this(reason, cost, emeralds, reputation, needed, slots, false);
        }

        /** The used personal slots are not known (old callers and tests): 0. */
        public RecruitOffer(RecruitRules.Reason reason, int cost, int emeralds, int reputation, int needed, int slots, boolean pair) {
            this(reason, cost, emeralds, reputation, needed, slots, pair, 0);
        }

        public RecruitOffer {
            if (reason == null || reason == RecruitRules.Reason.NOT_RECRUITABLE) reason = RecruitRules.Reason.NONE;
        }

        public boolean shown() {
            return reason != RecruitRules.Reason.NONE;
        }

        public static final StreamCodec<ByteBuf, RecruitOffer> STREAM_CODEC = StreamCodec.composite(
                RecruitRules.Reason.STREAM_CODEC, RecruitOffer::reason,
                ByteBufCodecs.VAR_INT, RecruitOffer::cost,
                ByteBufCodecs.VAR_INT, RecruitOffer::emeralds,
                ByteBufCodecs.VAR_INT, RecruitOffer::reputation,
                ByteBufCodecs.VAR_INT, RecruitOffer::needed,
                ByteBufCodecs.VAR_INT, RecruitOffer::slots,
                ByteBufCodecs.BOOL, RecruitOffer::pair,
                ByteBufCodecs.VAR_INT, RecruitOffer::used,
                RecruitOffer::new);
    }

    /**
     * The board's Move in / Move out card for one of the viewer's own guards. {@code kind} {@link MoveRules.Kind#NONE}: no
     * card; {@code IN}: a personal guard listed on the board; {@code OUT}: an owned member of the board's settlement.
     * {@code reason} OK draws an active card; any other reason a greyed-out one with {@code count} / {@code cap} (members
     * and settlement cap for FULL, personal guards and personal cap for NO_SLOT). Only drawing depends on it.
     */
    public record MoveOffer(MoveRules.Kind kind, MoveRules.Reason reason, int count, int cap) {
        public static final MoveOffer NONE = new MoveOffer(MoveRules.Kind.NONE, MoveRules.Reason.OK, 0, 0);

        public MoveOffer {
            if (kind == null) kind = MoveRules.Kind.NONE;
            if (reason == null) reason = MoveRules.Reason.OK;
        }

        public boolean shown() {
            return kind != MoveRules.Kind.NONE;
        }

        public static final StreamCodec<ByteBuf, MoveOffer> STREAM_CODEC = StreamCodec.composite(
                MoveRules.Kind.STREAM_CODEC, MoveOffer::kind,
                MoveRules.Reason.STREAM_CODEC, MoveOffer::reason,
                ByteBufCodecs.VAR_INT, MoveOffer::count,
                ByteBufCodecs.VAR_INT, MoveOffer::cap,
                MoveOffer::new);
    }

    /** How this guard follows, for this viewer (see {@link FollowState}); picks Follow or Unfollow on the card. */
    public record Follow(FollowState state) {
        public static final Follow NONE = new Follow(FollowState.NONE);

        public Follow {
            if (state == null) state = FollowState.NONE;
        }

        public static final StreamCodec<ByteBuf, Follow> STREAM_CODEC = StreamCodec.composite(
                FollowState.STREAM_CODEC, Follow::state,
                Follow::new);
    }

    public static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, GuardStatus> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, GuardStatus::stuck,
            GuardKind.STREAM_CODEC, GuardStatus::kind,
            ByteBufCodecs.VAR_INT, GuardStatus::orders,
            RecruitOffer.STREAM_CODEC, GuardStatus::recruit,
            MoveOffer.STREAM_CODEC, GuardStatus::move,
            Ownership.STREAM_CODEC, GuardStatus::ownership,
            Follow.STREAM_CODEC, GuardStatus::follow,
            UUIDUtil.STREAM_CODEC, GuardStatus::guard,
            GuardAssignment.STREAM_CODEC, GuardStatus::assignment,
            ByteBufCodecs.BOOL, GuardStatus::mounted,
            ByteBufCodecs.BOOL, GuardStatus::canSwap,
            ByteBufCodecs.BOOL, GuardStatus::mountOrdered,
            ByteBufCodecs.optional(RideInfo.STREAM_CODEC), GuardStatus::ride,
            GuardStatus::new);
}
