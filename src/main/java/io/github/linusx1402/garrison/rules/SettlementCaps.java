package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.model.Settlement;

/**
 * The guard caps (Phase 3 "Caps"). A settlement holds at most {@link #capFor} members, owned or not; a player owns at
 * most {@link #personalCap} personal guards (owned, member of nothing). Guards already over a cap stay; nothing new
 * joins until the count is below it ({@link #hasRoom}).
 */
public final class SettlementCaps {
    private SettlementCaps() {}

    /**
     * The member cap of {@code settlement}. This is the one design hook for later growth (spec "Future growth"): steps
     * unlocked by reputation rank, a paid upgrade, villager count or jobs, quests or special blocks are added here and
     * nowhere else. Today it is {@code settlementGuardCap} for every settlement.
     */
    public static int capFor(Settlement settlement) {
        return capFor(settlement, GarrisonConfig.SETTLEMENT_GUARD_CAP.get());
    }

    /** Pure form of {@link #capFor(Settlement)} with the configured value passed in (unit tests). */
    public static int capFor(Settlement settlement, int configured) {
        return Math.max(0, configured);
    }

    /** {@code personalGuardCap}: the most personal guards one player may own. */
    public static int personalCap() {
        return Math.max(0, GarrisonConfig.PERSONAL_GUARD_CAP.get());
    }

    /** True while one more guard may join: {@code count < cap}. */
    public static boolean hasRoom(int count, int cap) {
        return count < cap;
    }

    /** True when the count is over the cap (shown in red): {@code count > cap}. At the cap is full, not over. */
    public static boolean over(int count, int cap) {
        return count > cap;
    }
}
