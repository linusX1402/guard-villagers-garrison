package io.github.linusx1402.garrison.rules;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Moving an owned guard into or out of a settlement at its board (spec Phase 3, "Personal guards and strays"), and the
 * conversion gate's checks. Pure: the caller passes the counts and caps, so the server action and the snapshot use the
 * same order of checks.
 */
public final class MoveRules {
    private MoveRules() {}

    /** Which move card the board shows for a guard: none, "Move in" (a personal guard) or "Move out" (an owned member). */
    public enum Kind {
        NONE, IN, OUT;

        public static final StreamCodec<ByteBuf, Kind> STREAM_CODEC = ByteBufCodecs.idMapper(i -> {
            Kind[] all = values();
            if (i < 0 || i >= all.length) throw new io.netty.handler.codec.DecoderException("Unknown move kind " + i);
            return all[i];
        }, Kind::ordinal);
    }

    /** Why a move can or cannot happen now, for a guard the viewer owns. */
    public enum Reason {
        OK, TOO_FAR, FULL, NO_SLOT,
        /** An owned settlement takes guards from its managers only. Appended: the codec follows the ordinal. */
        NOT_MANAGER;

        public static final StreamCodec<ByteBuf, Reason> STREAM_CODEC = ByteBufCodecs.idMapper(i -> {
            Reason[] all = values();
            if (i < 0 || i >= all.length) throw new io.netty.handler.codec.DecoderException("Unknown move reason " + i);
            return all[i];
        }, Reason::ordinal);
    }

    /** Moving an own personal guard in: it must be near the board (or on the owner's roster and loaded), then the settlement needs room. */
    public static Reason moveIn(boolean near, int members, int settlementCap) {
        if (!near) return Reason.TOO_FAR;
        if (!SettlementCaps.hasRoom(members, settlementCap)) return Reason.FULL;
        return Reason.OK;
    }

    /** {@link #moveIn(boolean, int, int)} after the settlement rule: an owned settlement takes guards from its managers only. */
    public static Reason moveIn(boolean mayMoveIn, boolean near, int members, int settlementCap) {
        if (!mayMoveIn) return Reason.NOT_MANAGER;
        return moveIn(near, members, settlementCap);
    }

    /** Moving an own member out: the owner needs a free personal slot (also refused while over the cap). */
    public static Reason moveOut(int personal, int personalCap) {
        return SettlementCaps.hasRoom(personal, personalCap) ? Reason.OK : Reason.NO_SLOT;
    }

    /** Why a villager conversion is refused, in the order the checks run. */
    public enum Convert { OK, NO_REPUTATION, NO_SLOT }

    /** Converting a villager needs {@code minReputation} and a free personal slot; creative players are checked too. */
    public static Convert convert(double reputation, double minReputation, int personal, int personalCap) {
        if (reputation < minReputation) return Convert.NO_REPUTATION;
        if (!SettlementCaps.hasRoom(personal, personalCap)) return Convert.NO_SLOT;
        return Convert.OK;
    }
}
