package io.github.linusx1402.garrison.rules;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Recruiting a village guard (spec Phase 3, "Village guards"): the cost and the order of the checks. Pure: the caller
 * passes the config values and the player's state, so the server action and the snapshot use the same rule.
 */
public final class RecruitRules {
    private RecruitRules() {}

    /** Why a guard can or cannot be recruited, in the order the checks run. {@link #NONE}: no Recruit button at all. */
    public enum Reason {
        NONE, OK, NOT_RECRUITABLE, NO_REPUTATION, NO_SLOT, NO_EMERALDS;

        public static final StreamCodec<ByteBuf, Reason> STREAM_CODEC = ByteBufCodecs.idMapper(i -> {
            Reason[] all = values();
            if (i < 0 || i >= all.length) throw new io.netty.handler.codec.DecoderException("Unknown recruit reason " + i);
            return all[i];
        }, Reason::ordinal);
    }

    /** {@code base + step × ownedFromHere}; never negative, saturates instead of overflowing. */
    public static int cost(int ownedFromHere, int base, int step) {
        long cost = (long) Math.max(0, base) + (long) Math.max(0, step) * Math.max(0, ownedFromHere);
        return (int) Math.min(Integer.MAX_VALUE, cost);
    }

    /**
     * The first failing check, else {@link Reason#OK}: not a village guard, too little reputation, no free personal slot
     * (also refused while over the cap), too few emeralds. A creative player pays nothing, so the emerald check is skipped;
     * every other check applies.
     */
    public static Reason check(boolean villageGuard, double reputation, double minReputation, int personal, int personalCap,
                               int emeralds, int cost, boolean creative) {
        if (!villageGuard) return Reason.NOT_RECRUITABLE;
        if (reputation < minReputation) return Reason.NO_REPUTATION;
        if (personal >= personalCap) return Reason.NO_SLOT;
        if (!creative && emeralds < cost) return Reason.NO_EMERALDS;
        return Reason.OK;
    }
}
