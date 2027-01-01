package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.ByteBufCodecs;
import io.github.linusx1402.garrison.reputation.RankProgress;
import net.minecraft.network.codec.StreamCodec;

/**
 * What the Personal Guards screen draws (M4-S4), built from the saved roster plus loaded guards only (no chunk is loaded to
 * build it). Only the viewer's own guards: {@code personal} are the owned guards in no settlement, {@code settlementOwned}
 * the owned members of settlements (read-only except Move out). Both lists are capped; the counts are the real numbers.
 *
 * @param camp                the viewer's camp for the map, if they have one
 * @param nearBoard           a bound Scribe's Desk within board reach of the viewer, for "Move to settlement"
 * @param playerPos           where the viewer stands, with the dimension (the base of the distances)
 * @param hasRank             the viewer has the commander rank (assigning guards needs it; rename and dismiss of an own personal guard do not)
 * @param personalCap         the personal guard cap
 * @param personalCount       how many personal guards the viewer has (may exceed the cap)
 * @param settlementOwnedCount how many owned settlement guards the viewer has
 * @param rank                the viewer's standing and rank progress, for the Standing page of the screen (no activity log)
 * @param trusted             the viewer's personal trust list, sorted by name
  * @param addable             names of players online the viewer may add to it now (empty without the rank)
 * @param settlements         the viewer's settlements with the number of guards there, sorted by name; counts cover all guards, also those cut from the row list
 */
public record PersonalView(List<PersonalRow> personal, List<PersonalRow> settlementOwned, Optional<CampSummary> camp,
                           Optional<NearBoard> nearBoard, GlobalPos playerPos, boolean hasRank, int personalCap, int personalCount,
                           int settlementOwnedCount, RankProgress rank, List<TrustEntry> trusted, List<String> addable,
                           List<SettlementTally> settlements) {
    /** Without a settlement tally (old callers and tests). */
    public PersonalView(List<PersonalRow> personal, List<PersonalRow> settlementOwned, Optional<CampSummary> camp,
                        Optional<NearBoard> nearBoard, GlobalPos playerPos, boolean hasRank, int personalCap, int personalCount,
                        int settlementOwnedCount, RankProgress rank, List<TrustEntry> trusted, List<String> addable) {
        this(personal, settlementOwned, camp, nearBoard, playerPos, hasRank, personalCap, personalCount, settlementOwnedCount, rank,
                trusted, addable, PersonalRows.tally(settlementOwned));
    }

    /** Without a trust list (tests, the empty view). */
    public PersonalView(List<PersonalRow> personal, List<PersonalRow> settlementOwned, Optional<CampSummary> camp,
                        Optional<NearBoard> nearBoard, GlobalPos playerPos, boolean hasRank, int personalCap, int personalCount,
                        int settlementOwnedCount, RankProgress rank) {
        this(personal, settlementOwned, camp, nearBoard, playerPos, hasRank, personalCap, personalCount, settlementOwnedCount, rank, List.of(), List.of(), PersonalRows.tally(settlementOwned));
    }

    /**
     * A bound board in reach: where it stands, the shown name of its settlement and how full the settlement is (for the
     * greyed-out reason of Move to settlement).
     */
    public record NearBoard(BlockPos pos, String settlementName, int members, int cap) {
        public NearBoard {
            settlementName = settlementName == null ? "" : settlementName.length() <= NetLimits.TEXT ? settlementName
                    : settlementName.substring(0, NetLimits.TEXT);
        }

        public static final StreamCodec<ByteBuf, NearBoard> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, NearBoard::pos,
                ByteBufCodecs.stringUtf8(NetLimits.TEXT), NearBoard::settlementName,
                ByteBufCodecs.VAR_INT, NearBoard::members,
                ByteBufCodecs.VAR_INT, NearBoard::cap,
                NearBoard::new);
    }

    public PersonalView {
        trusted = List.copyOf(trusted);
        addable = List.copyOf(addable);
        settlements = settlements.size() > NetLimits.SETTLEMENT_TALLIES ? List.copyOf(settlements.subList(0, NetLimits.SETTLEMENT_TALLIES))
                : List.copyOf(settlements);
        personal = personal.size() > NetLimits.PERSONAL_ROWS ? List.copyOf(personal.subList(0, NetLimits.PERSONAL_ROWS)) : List.copyOf(personal);
        settlementOwned = settlementOwned.size() > NetLimits.OWNED_ROWS ? List.copyOf(settlementOwned.subList(0, NetLimits.OWNED_ROWS))
                : List.copyOf(settlementOwned);
    }

    public static final StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, PersonalView> STREAM_CODEC = StreamCodec.composite(
            PersonalRow.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.PERSONAL_ROWS)), PersonalView::personal,
            PersonalRow.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.OWNED_ROWS)), PersonalView::settlementOwned,
            ByteBufCodecs.optional(CampSummary.STREAM_CODEC), PersonalView::camp,
            ByteBufCodecs.optional(NearBoard.STREAM_CODEC), PersonalView::nearBoard,
            GlobalPos.STREAM_CODEC, PersonalView::playerPos,
            ByteBufCodecs.BOOL, PersonalView::hasRank,
            ByteBufCodecs.VAR_INT, PersonalView::personalCap,
            ByteBufCodecs.VAR_INT, PersonalView::personalCount,
            ByteBufCodecs.VAR_INT, PersonalView::settlementOwnedCount,
            BoardSnapshot.RANK_CODEC, PersonalView::rank,
            Tail.STREAM_CODEC, v -> new Tail(v.trusted, v.addable, v.settlements),
            (personal, owned, camp, board, pos, rank, cap, count, ownedCount, progress, tail) -> new PersonalView(personal, owned, camp, board, pos,
                    rank, cap, count, ownedCount, progress, tail.trusted, tail.addable, tail.settlements));

    /** The last three lists in one codec: the composite codec has a field limit. */
    private record Tail(List<TrustEntry> trusted, List<String> addable, List<SettlementTally> settlements) {
        static final StreamCodec<ByteBuf, Tail> STREAM_CODEC = StreamCodec.composite(
                TrustEntry.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.TRUSTED_PLAYERS)), Tail::trusted,
                ByteBufCodecs.stringUtf8(NetLimits.TEXT).apply(ByteBufCodecs.list(NetLimits.TRUSTED_PLAYERS)), Tail::addable,
                SettlementTally.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.SETTLEMENT_TALLIES)), Tail::settlements,
                Tail::new);
    }

    /** Zero standing: the placeholder of {@link #empty} (the 150 and 200 breakpoints are the defaults). */
    public static final RankProgress NO_RANK = new RankProgress(0, 100, 0, 25, false, false, false, 150, 200);

    /** Nothing: no guards, no camp (the state before the first view arrives, and tests). */
    public static PersonalView empty(GlobalPos playerPos, int personalCap) {
        return new PersonalView(List.of(), List.of(), Optional.empty(), Optional.empty(), playerPos, false, personalCap, 0, 0, NO_RANK);
    }
}
