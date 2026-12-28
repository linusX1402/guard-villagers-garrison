package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.rules.ClaimState;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Who owns the board's settlement and what the viewer may do about it, all computed by the server.
 *
 * @param ownerName          the owner's name, empty when unowned (or no name is known)
 * @param viewerIsOwner      the viewer owns the settlement
 * @param viewerManages      the viewer owns or is whitelisted (unowned: has the rank)
 * @param mayRenameOrDissolve the owner, or an operator for an unowned settlement
 * @param claim              whether the viewer may claim it now
 * @param price              the claim price in emeralds (0 for creative players)
 * @param whitelist          sorted by name; only filled for the owner and whitelisted players
 * @param blacklist          sorted by name; only filled for the owner and whitelisted players
 * @param addable            names of players online who could be added (owner only)
 * @param transferTargets    whitelisted players the owner may hand the settlement to now (rank, below the limit), owner only
 */
public record AccessView(String ownerName, boolean viewerIsOwner, boolean viewerManages, boolean mayRenameOrDissolve,
                         ClaimState claim, int price, List<TrustEntry> whitelist, List<TrustEntry> blacklist,
                         List<String> addable, List<TrustEntry> transferTargets) {
    /** Nothing known: unowned, nothing allowed. */
    public static final AccessView NONE = new AccessView("", false, false, false, ClaimState.OWNED, 0,
            List.of(), List.of(), List.of(), List.of());

    public AccessView {
        whitelist = List.copyOf(whitelist);
        blacklist = List.copyOf(blacklist);
        addable = List.copyOf(addable);
        transferTargets = List.copyOf(transferTargets);
    }

    private static final StreamCodec<ByteBuf, List<TrustEntry>> ENTRIES = TrustEntry.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.TRUSTED_PLAYERS));

    public static final StreamCodec<ByteBuf, AccessView> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), AccessView::ownerName,
            ByteBufCodecs.BOOL, AccessView::viewerIsOwner,
            ByteBufCodecs.BOOL, AccessView::viewerManages,
            ByteBufCodecs.BOOL, AccessView::mayRenameOrDissolve,
            ByteBufCodecs.idMapper(i -> ClaimState.values()[Math.floorMod(i, ClaimState.values().length)], ClaimState::ordinal), AccessView::claim,
            ByteBufCodecs.VAR_INT, AccessView::price,
            ENTRIES, AccessView::whitelist,
            ENTRIES, AccessView::blacklist,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT).apply(ByteBufCodecs.list(NetLimits.TRUSTED_PLAYERS)), AccessView::addable,
            ENTRIES, AccessView::transferTargets,
            AccessView::new);
}
