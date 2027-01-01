package io.github.linusx1402.garrison.rules;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import java.util.List;

/**
 * Recruiting a village guard or a stray (spec Phase 3, "Village guards" and "Personal guards and strays"): the cost and
 * the order of the checks. Pure: the caller passes the config values and the player's state, so the server action and
 * the snapshot use the same rule.
 */
public final class RecruitRules {
    private RecruitRules() {}

    /** Why a guard can or cannot be recruited, in the order the checks run. {@link #NONE}: no Recruit button at all. */
    public enum Reason {
        NONE, OK, NOT_RECRUITABLE, NO_REPUTATION, NO_SLOT, NO_EMERALDS,
        /** A village guard of an owned settlement is recruited by its managers only. Appended: the codec follows the ordinal. */
        NOT_MANAGER;

        public static final StreamCodec<ByteBuf, Reason> STREAM_CODEC = ByteBufCodecs.idMapper(i -> {
            Reason[] all = values();
            if (i < 0 || i >= all.length) throw new io.netty.handler.codec.DecoderException("Unknown recruit reason " + i);
            return all[i];
        }, Reason::ordinal);
    }

    /**
     * What kind of guard is asked for: an unowned member of an existing settlement ({@link #VILLAGE}), a guard with no
     * owner and no settlement that is not waiting for its worldgen village ({@link #STRAY}), or anything else.
     */
    public enum Target { VILLAGE, STRAY, NONE }

    /** {@code base + step × ownedFromHere}; never negative, saturates instead of overflowing. */
    public static int cost(int ownedFromHere, int base, int step) {
        long cost = (long) Math.max(0, base) + (long) Math.max(0, step) * Math.max(0, ownedFromHere);
        return (int) Math.min(Integer.MAX_VALUE, cost);
    }

    /**
     * The emerald cost for a target: a village guard costs {@link #cost(int, int, int)}, a stray the flat
     * {@code strayCost} (no step, {@code ownedFromHere} unused), anything else 0. Never negative.
     */
    public static int cost(Target target, int ownedFromHere, int base, int step, int strayCost) {
        return switch (target) {
            case VILLAGE -> cost(ownedFromHere, base, step);
            case STRAY -> Math.max(0, strayCost);
            case NONE -> 0;
        };
    }

    /** Which of the guard's gear slots a piece sits in; each has its own configurable weight. */
    public enum GearSlot { ARMOUR, WEAPON, OFFHAND }

    /** One piece of worn or held gear: its slot and its material {@code tier} (see the {@code TIER_*} constants). */
    public record Piece(GearSlot slot, double tier) {}

    public static final double TIER_LEATHER = 0.5;
    /** Golden, chainmail, copper. */
    public static final double TIER_LIGHT = 0.75;
    /** Iron; also the default for an item of unknown (modded) material. */
    public static final double TIER_IRON = 1.0;
    public static final double TIER_DIAMOND = 1.5;
    public static final double TIER_NETHERITE = 2.0;

    /** The surcharge never exceeds this many times the price it is added to. */
    public static final int MAX_SURCHARGE_FACTOR = 2;

    /**
     * The extra emeralds a guard's gear adds to {@code price}: {@code round(price × Σ(slotPercent × tier) / 100)} with
     * {@link Math#round}, so a lone crossbow (weapon 10%, tier 1.0) on price 8 gives round(0.8) = 1. Never negative,
     * capped at {@code price ×} {@link #MAX_SURCHARGE_FACTOR}; negative percentages count as 0, empty gear adds nothing.
     */
    public static int gearSurcharge(int price, List<Piece> pieces, int armourPercent, int weaponPercent, int offhandPercent) {
        if (price <= 0 || pieces == null || pieces.isEmpty()) return 0;
        double weight = 0;
        for (Piece piece : pieces) {
            int percent = switch (piece.slot()) {
                case ARMOUR -> armourPercent;
                case WEAPON -> weaponPercent;
                case OFFHAND -> offhandPercent;
            };
            weight += Math.max(0, percent) * Math.max(0.0, piece.tier());
        }
        long extra = Math.round(price * weight / 100.0);
        long cap = Math.min((long) price * MAX_SURCHARGE_FACTOR, Integer.MAX_VALUE - price);
        return (int) Math.max(0, Math.min(extra, cap));
    }

    /** {@code cost + gearSurcharge(cost, ...)}: the total the card shows and the charge takes. 0 stays 0. */
    public static int costWithGear(int cost, List<Piece> pieces, int armourPercent, int weaponPercent, int offhandPercent) {
        return cost + gearSurcharge(cost, pieces, armourPercent, weaponPercent, offhandPercent);
    }

    /**
     * A guard recruited while riding its own mount costs {@code surcharge} on top: it keeps the horse. A free
     * recruit (creative) stays free; never overflows, a negative surcharge counts 0.
     */
    public static int withMountSurcharge(int cost, boolean mounted, int surcharge) {
        if (!mounted || cost <= 0) return cost;
        return (int) Math.min(Integer.MAX_VALUE, (long) cost + Math.max(0, surcharge));
    }

    /**
     * The first failing check, else {@link Reason#OK}: not recruitable, too little reputation (village guards only; a
     * stray needs none), no free personal slot (also refused while over the cap), too few emeralds. A creative player
     * pays nothing, so the emerald check is skipped; every other check applies.
     */
    public static Reason check(Target target, double reputation, double minReputation, int personal, int personalCap,
                               int emeralds, int cost, boolean creative) {
        return check(target, reputation, minReputation, personal, personalCap, emeralds, cost, creative, 1);
    }

    /** As above for {@code slots} guards at once (2 for a pair on one mount): all of them need a free personal slot. */
    public static Reason check(Target target, double reputation, double minReputation, int personal, int personalCap,
                               int emeralds, int cost, boolean creative, int slots) {
        if (target == null || target == Target.NONE) return Reason.NOT_RECRUITABLE;
        if (target == Target.VILLAGE && reputation < minReputation) return Reason.NO_REPUTATION;
        if (personal + Math.max(1, slots) > personalCap) return Reason.NO_SLOT;
        if (!creative && emeralds < cost) return Reason.NO_EMERALDS;
        return Reason.OK;
    }

    /** {@link #check(Target, double, double, int, int, int, int, boolean)} after the settlement rule for village guards. */
    public static Reason check(Target target, boolean mayRecruitHere, double reputation, double minReputation, int personal,
                               int personalCap, int emeralds, int cost, boolean creative) {
        return check(target, mayRecruitHere, reputation, minReputation, personal, personalCap, emeralds, cost, creative, 1);
    }

    /** As above for {@code slots} guards at once. */
    public static Reason check(Target target, boolean mayRecruitHere, double reputation, double minReputation, int personal,
                               int personalCap, int emeralds, int cost, boolean creative, int slots) {
        if (target == Target.VILLAGE && !mayRecruitHere) return Reason.NOT_MANAGER;
        return check(target, reputation, minReputation, personal, personalCap, emeralds, cost, creative, slots);
    }

    /** {@link #check(Target, double, double, int, int, int, int, boolean)} for a village guard or nothing. */
    public static Reason check(boolean villageGuard, double reputation, double minReputation, int personal, int personalCap,
                               int emeralds, int cost, boolean creative) {
        return check(villageGuard ? Target.VILLAGE : Target.NONE, reputation, minReputation, personal, personalCap,
                emeralds, cost, creative);
    }
}
